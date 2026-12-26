# Request trends

**Draft contract.** The [file summary](#file-summary) is implemented in 0.14.3 as a beta, with a first [Trends view of days](#beta-view-of-days), rendered on the server; the page of several days below, its comparisons and its measures are proposed for 0.14.4 and not implemented. The [roadmap](../../ROADMAP.md#bounded-log-analysis) tracks them. The Requests view is described in [request logs](logs.md#request-logs).

**Beta.** The output of the file summary may change, without notice, until the Trends view of several days uses it. `GetRequestTrend` and its classes have Berlioz's `@Beta` annotation. Like the other generators of the admin pages, it is designed for those pages: a host may call it, at its own risk.

A Trends view on the Logs page shows the requests of one day, one week or two weeks from daily request logs, to see patterns (quiet periods, weekends) and compare days or weeks. It requires `VIEW` and is read-only. It complements the Requests view, which explains one file in detail with filters.

## Principles

- **One file per request.** The browser asks for the summary of each file in turn and combines them. No request reads a whole period, so its work is bounded by one file whatever the period.
- **Whole files.** A day read in part cannot be compared with another. A file is read up to a fixed ceiling, and what is not covered is shown as missing, never as zero.
- **One precision.** Requests are always counted in 5-minute buckets. Coarser steps are sums made by the browser, so changing the step reads nothing again.
- **No cost to the application's requests.** Everything comes from the log files: no filter, listener or session tracking.

## Series

Files are grouped in series, so that a period can be read from the files of one log.

- The series of a file is its directory and its name without its date, the separator next to the date, an index after the date (`.1`) and `.gz`. `2026_12_09.request.log` is in the series `request.log`; `access.2026-12-09.1.log.gz` and the live `access.log` are both in `access.log`.
- Dates are those `GetRequestLog` recognizes in names. A series needs at least one dated file. A name with a month only has no date.
- When a file and its archive are both present (`x.log` and `x.log.gz`, while it is compressed), only the text file is used.
- An undated file of a series is its live file, taken as the most recent.
- A series has an opaque ID, derived from its real directory and name as file IDs are. Only listed files are in a series; nothing from the client is made into a path.
- As in the Requests view, series whose name contains `request` or `access` are offered first, the others with "Show all log files".

Files are selected by the date in their name, with one more day on each side of the period: Jetty names its files by GMT days by default, so a day in the server's zone can span two files. Requests are placed by their own time, never by the name of their file. At most 512 files are used for a period, the most recent ones, since a log also split by size can have dozens of files a day; the page says when there are more.

## File summary

`GetRequestTrend`, in the service `bzadmin-logs-trends-file` (`GET /bzadmin/logs/trends/file?id=…`), summarizes one listed file. Lines are read and recognized as for [request logs](logs.md#formats). Without `id`, it writes `<no-log reason="no-file"/>` with a 200 and reads nothing, as the Requests view does.

### Reads

- At most 1 GiB of text: the last 1 GiB of a text file, or an archive from its start, up to 1 GiB of text and 1 GiB compressed. This ceiling is fixed: the host's limit for a detailed analysis does not apply.
- A read takes an analysis permit, shared with the Requests view, and answers `busy` (503) when none is free in time.
- There are no filters. Each one would mean reading every file again.

### Counts

| Count | Per | Kept |
| --- | --- | --- |
| Requests, and those of the classes `2xx` to `5xx` | 5 minutes | Buckets with requests |
| Bytes sent, as logged | 5 minutes | The same |
| Requests of robots and tools (`AgentGroup` kinds `bot` and `tool`) | 5 minutes | The same |
| Active clients | Hour, in the server's zone | A sketch of 1024 bytes |

- Buckets are identified by the instant they start, so days when clocks change and offsets of 30 or 45 minutes are handled by the browser when it groups them in the server's zone. Only buckets with requests are written, in order.
- Hours start at the hour in the server's zone: in a zone at +05:45, at a quarter past the hour in UTC. When clocks go back, the repeated hour is a second hour with its own offset.
- At most 4320 buckets (15 days), and 360 hours, are kept for a file. Requests of other buckets or hours are counted in `outside` only, and the file is marked incomplete. `first` and `last` are those of the requests counted in buckets.
- Requests whose time does not parse are counted in `no-time`.

### Active clients

An active client is a distinct pair of address and User Agent that made a request in the hour, robots and tools excluded. Addresses are compared whole, IPv4 and IPv6, as log analysers usually do and as the Addresses table of the Requests view does. Without a User Agent field (NCSA), the address counts alone.

- **Estimate.** Clients are counted with HyperLogLog, 1024 registers of one byte, with linear counting for small numbers. The standard error is about 3%, whatever the number of clients, and the memory is fixed. The page always writes "about".
- **Sketch.** The client is hashed with 64-bit FNV-1a over the UTF-16 code units of the address, a line feed and the User Agent, then MurmurHash3's `fmix64`. The first 10 bits choose the register, which keeps the largest position of the first 1 bit of the other 54, from 1. The estimate is `0.7213 / (1 + 1.079 / 1024) × 1024² / Σ 2^-register`, or `1024 × ln(1024 / empty registers)` when that is at most 2560 and a register is empty, rounded. Only the server hashes; a reader merges and estimates. An hour without clients, such as one of robots only, has no `hour`.
- **Union.** The sketch of a longer period is the largest value of each register, so a client active in several hours or files counts once. Hourly numbers must not be added.
- **Not people.** Those who share an address and a browser version count once; one person with two devices, or whose address changes, counts more than once. Many devices change their IPv6 address, typically each day, so this affects the number for several days more than an hourly one. A robot that claims to be a browser is counted. The page calls them clients, not users, and explains this.
- **Behind a proxy.** When most requests come from one internal address, as `GetRequestLog` detects it, the number means nothing: the file has `proxy`, and the page shows the note of the Requests view instead of the clients. Only internal addresses are counted for this, at most 256 of them; the clients are still written.

A sketch holds no address or User Agent, and none can be read from it.

### Cache

Summaries are kept in memory so that opening the view again reads only what changed.

- An entry is found by the path of the file and used while its size and time last modified are the same. A file that grows, not smaller nor older, such as the live file, keeps its entry for 60 seconds from when it was read, so that it is read at most once a minute however often the view is opened; until then the requests added since are not shown. A file that changed while it was read is kept the same way.
- At most 8 MiB together, the least recently used leaving first. A daily file takes about 50 KB, a file that covers an hour or two a few KB.
- Only the counts and sketches above are kept: no line, address, path or User Agent. This is a change from the Requests view, which keeps nothing.
- Nothing is written to disk. The cache is lost on restart. It changes no result but the minute a growing file may be behind, so the operation remains a read.

### Output

```xml
<request-trend id="0123456789abcdef" name="2026_12_09.request.log" size="314572800" read="314572800"
               complete="true" lines="1172400" recognized="1172396" no-time="0" outside="0"
               first="2026-12-09T00:00:02+11:00" last="2026-12-09T23:59:58+11:00"
               zone="Australia/Sydney" step="300">
  <buckets>
    <bucket start="2026-12-09T00:00:00+11:00" count="410" count-2xx="380" count-3xx="10"
            count-4xx="20" count-5xx="0" bytes="5123456" robots="52"/>…
  </buckets>
  <clients precision="10">
    <hour start="2026-12-09T00:00:00+11:00" estimate="1240">AAMBAgAF…</hour>…
  </clients>
</request-trend>
```

- The text of `hour` is the sketch, its registers in Base64; in JSON, `sketch`. `estimate` is for readers of the XML or JSON that do not combine hours.
- In JSON, buckets and hours are in `values`: `{"buckets":{"values":[…]},"clients":{"precision":10,"values":[…]}}`.
- `complete` is `false` when the file was not read whole or has requests outside the buckets. Archives add `compressed` and `stopped`, and a partial read adds `from`, as in `request-log`.
- JSON has the same fields, in camel case where hyphenated.
- Errors, as `no-log`: not found (404) and `busy` (503).

## Page

### Beta: view of days

In 0.14.3, the Trends view (`/bzadmin/logs/trends`, service `bzadmin-logs-trends`) shows days of a daily request log, from `GetRequestTrends`, rendered on the server; the page of `bzadmin-logs-trends-file` shows the view of one file, without the form.

- **Daily request logs:** `RequestSeries` groups the request logs (named with "request" or "access") of a source by their name without its date: `logs/2026_12_09.request.log` and `logs/2026_12_10.request.log.gz` are `logs/*.request.log`. A day has one file, a text file rather than an archive, then the first by name; files split by size on the same day are series of their own. Files without a date in their name are not in the view: the Requests view analyses them.
- **Form:** the request log, when there are several (`log`, by default the one with the most recent file), and a button for each of the last 14 days to the most recent file, a checkbox (`day`, repeated), those without a file disabled. The size of each file is below its button, on disk for an archive (marked `gz`). By default the most recent day is selected. The script shows the days as soon as one is checked; without it, a button does.
- **Reads:** each day selected is the summary of its file, from the cache while the file is unchanged, so that selecting one more day reads only its file; the log being written is read again at most once a minute, its summary used until then without the requests added since; at most 14. When the permits are taken, the page says so and shows no summary.
- **One day:** from midnight to midnight in the server's zone, always, as the chart by hour of the Requests view: the date in the name of the file when the file has requests that day, otherwise the day of the last request. For one day, the requests of other days are not shown, and the page says how many. A file named by GMT day on a server in another zone shows part of the day of its name, consistently for every file: a file covers the time from its first to its last request, extended to midnight when it has requests the day before or after; the rest of the day is a gap, never zero.
- **Key metrics:** four, as on the other pages: requests, with the share of robots and tools; the share of `5xx`; the busiest hour, with its requests and active clients (none behind a proxy); and the quietest hour that the file covers whole. For several days: the requests of a day, the average of the days that the files cover whole (of all days when none is, which the page says); the share of `5xx` of all; and the busiest and quietest hours of the average day, the busiest with the most requests in that hour on any day.
- **Requests:** as their rate an hour, by 5, 10, 15, 20 or 30 minutes, as a smooth line over a gradient: the total, or the requests of one class of status, each on its own scale (a switch, without script). The page gives the slots of 5 minutes (288 points); the script adds them up by the interval chosen, without reading the file again, and remembers it in the browser. A rate an hour compares across intervals and with the hours of the key metrics and the table; it counts the minutes that the file covers, so that an interval at the start or end of the file is not diluted. A tooltip gives the requests of the interval and their rate. A slot without requests is zero where the file covers it.
- **Several days:** a thin line for each day, in a lighter colour of the measure, and their average, emphasized in the colour of text over the gradient, with a legend. The average of a slot is that of the days that cover it.
- **Active clients:** by hour, on the same axis, in the same way, or the proxy note.
- **Missing lines:** one callout gives the number of lines left out of the days shown, those that are not requests and those whose time cannot be read, without a note for each file.
- **By hour:** a table of the same values for the hours covered, each hour with requests linking to the Requests view of the file with that hour; for several days, the average day, without links.

Slots are by local time of the server's zone: when clocks go back, the repeated hour adds up into one, its clients the larger estimate; when they go forward, the hour skipped is zero. The page never includes the sketches. The page of several days below may replace this view.

### Several days (0.14.4)

The Trends view is a tab after Requests, at `/bzadmin/logs/trends` (service `bzadmin-logs-trends`). `ListRequestSeries` writes the series, their files with ID, date and size, and today's date in the server's zone. Without a series, the page shows the selector and reads no file.

| Parameter | Values | Default |
| --- | --- | --- |
| `series` | The ID of a series | None |
| `period` | `1`, `7` or `14` days | `7` |
| `end` | The last day, `yyyy-mm-dd` | Today |
| `step` | Minutes: `5`, `15` or `60` for a day, `15` or `60` for a week, `60` for two weeks | `15` for a day, otherwise `60` |
| `compare` | `none`, `previous` (the period before) or, for a day, `week` (the same day a week earlier) | `none` |

A value that is not allowed is replaced by the default. Two weeks cannot be compared, so 14 days, and the days at their edges, are the most a view loads. A chart has at most 672 points in a series.

### Loading

- The files are requested one at a time, the most recent first, and the charts fill in. The page says how many files are loaded and how many remain.
- Changing the period loads only the files not yet loaded in the page. Leaving the view or choosing another series stops the requests that remain; the read in progress on the server ends on its own.
- After `busy`, a file is tried again up to three times, at longer intervals. A file that still fails is named, with a Retry button, and the others are shown.
- The view needs script. Without it, the page says so and links to the Requests view of each file.

### Charts

- **Key metrics:** four, as in the view of days: requests a day, over complete days, with the share of robots and tools; share of `5xx`; the busiest hour, with its active clients; and the quietest hour, over the part covered.
- **Over time:** the measure chosen (requests, errors, bytes, robots or active clients) at the step chosen, with the compared period as a second line aligned by local time of day. Active clients are always by hour.
- **Hour by day:** for a week or two, a grid of the 24 hours of each day, coloured by the measure, whose values are also text for assistive technology.
- **By day:** a table of the days with their totals, active clients and coverage. A day links to the Requests view of its file.

Charts follow the rules of the existing ones: no color as the only key, a table of the same values, and no dependency beyond the frontend's own components.

### Coverage

- A file covers the time from its first to its last request. The time between two files that follow each other is covered too, so a quiet night is zero: files with consecutive dates or, when a day is split by size, with consecutive indexes, the first index of a day (0 or 1) following the last file of the day before. The rest is unknown: a missing index is a gap.
- Unknown time is a gap in a line and a hatched cell in the grid, never zero.
- A day is complete when all of it is covered by complete files. Today and other incomplete days are marked, and left out of the busiest and quietest hours.
- A comparison uses only the time covered in both periods, and says so when that is less than the whole.

## Privacy and security

- `GetRequestTrend` and `ListRequestSeries` check authorization themselves, including on direct invocation.
- Responses hold counts and sketches, not client data, and are not cached by the browser.
- Work is bounded by the ceiling of a read, the analysis permits, the 4320 buckets and the size of the cache. Names of files are written as text.

## Cost

On synthetic extended NCSA logs of 500,000 requests in 128 MiB, on an Apple M4 Pro with files already in the system's cache:

| Work | Time |
| --- | --- |
| Buckets by class | 0.59 s |
| With robots | 0.63 s |
| With robots and active clients | 0.74 s |
| Detailed analysis of the Requests view | 1.16 s |

A daily file of 300 MB is then about 1.7 s, and a first load of two weeks about 25 s, several times that on a slower server. The estimates of active clients were 2.2% from the exact number on average and 6.6% at most, for up to 19,500 clients in an hour. Four times the registers would only bring this to 1.3% and 4.2%.

## Tests

- **Series:** names of Jetty, logback and Tomcat, files split by size and a missing index, live files, a file beside its archive, the same name in two directories.
- **Summary:** buckets at their edges, days when clocks change, zones with offsets of 30 and 45 minutes, unparsed times, too many buckets, truncated files and archives, `proxy`.
- **Sketch:** error against exact counts from 1 to 100,000 clients, union across hours and files, and the same estimates in Java and JavaScript from shared samples.
- **Cache:** reuse, a file that grows or is replaced, eviction by size.
- **Frontend:** sums by step, periods aligned across clock changes, gaps, coverage, comparison, retry after `busy`, stopping.
- **Host:** authorization and direct invocation, XML and JSON, and that a week of files loads on each supported container.

## Not included

Filters, custom request-log patterns, periods over two weeks, exports, logged-in users and session counts. A trend by path or status code could be added later as a filter that reads every file again, on demand.
