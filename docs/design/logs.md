# Log files and recent events

The Logs page has two sources: bounded file reads, also analysed as [request logs](#request-logs), and optional live event capture. Both require the admin verdict. Logging libraries remain host dependencies; absent logback must leave the page usable with an explicit unsupported state. A third view, Configuration (`?view=config`), says whether logging is writing events: see [logging configuration](logging-configuration.md).

## File discovery and reads

`LogFiles` reads the host's `berlioz.admin.logs` property (comma-separated files/directories, relative paths based on the application data directory). When the property is absent, the optional logback adapter discovers file-appender directories. Requests select listed files by opaque ID; compatibility names are compared against allowed files, never converted into paths to open.

Directory discovery scans at most 10,000 entries per directory and lists up to 1000 recent regular `.log` files. Hidden files and directory-entry symlinks are excluded; the configured source itself may be a link. Reads recheck file identity and confinement rather than trusting client input.

The Files view selects a file with a form (`#switch-logs`) that works without script. Its options are grouped by the date in the file names, newest first, from `f:log-date` and `f:log-period` in `logs.xsl`; the listing's XML and JSON are not grouped. Undated files come first, under "Current", so the live log is selected by default; then daily files (`yyyy-mm-dd`) by month and monthly files (`yyyy-mm`) by year. A date has `-` or `_` between its parts, a year of 19xx or 20xx, a month of 01-12, and no adjoining digits. The name is used rather than the time last modified, which changes when files are copied or restored. Options are not grouped when no file is dated, and are prefixed with their directory when the files come from more than one place. The table of files is sorted by time last modified; it is replaced when a file is shown, so the form is then the only way to switch files.

`GetLogEntries`, `LogTail` and `LogCursor` implement initial tails, updates since a cursor and earlier lines before a cursor. Each read is limited to 4 MiB, defaults to 1000 lines, allows at most 5000 lines, and caps each line at 8192 characters. File identity/position in the cursor handles rotation and truncation; work never advances beyond the file size captured when opened. `LogReads` bounds concurrent reads. The UI reports truncation and supports loading earlier lines.

A line without a level, such as a stack trace, is shown in the colour of the line with a level that it follows. The lines that Berlioz prints on the console (`[BERLIOZ_INIT]` and others starting with `[BERLIOZ_`), in files that capture the standard output, have their prefix in pink (`.berlioz-prefix`), and the class `warn` or `error` from their own status only (`WARN`, `FAIL`). They neither take the level of the lines before them nor pass theirs on. Only lines that start with the prefix are recognized, so not those with a timestamp or ANSI codes before it. The development host's `devConsoleLogSamples` writes a sample of the current console format and one of the legacy format.

A raw log has two display options, so that fewer lines wrap on large screens. They are independent:

- **Text size:** Default, Smaller or Smallest; none is larger than the default.
- **Full width:** the log file shown (`#log-content`, with its heading and forms) takes the width of the window less a margin, the only content wider than the page. Off by default. The switch is not shown when the window has no more room than the page. The list of files and the other views keep the page width.

The script shows the options and applies them as `data-rawlog-size` and `data-rawlog-wide` on the page, so that they stay when another file is shown. It remembers them in the browser's `localStorage` (`bzadmin.rawlog-size` and `bzadmin.rawlog-wide`, see `lib/log-display.js`); they are not sent to the server. When storage is blocked, they last until the page is left.

## Compressed log files

Since 0.14.2.

Logback's rolling policies compress archived files with gzip when their file name pattern ends in `.gz`, for example `app.%d{yyyy-MM-dd}.%i.log.gz` gives `app.2026-12-01.0.log.gz`. The Files view lists these archives and reads them as complete, unchanging files. `.zip` archives, other compression formats and archives that hold several files are out of scope.

### Discovery and listing

- In a registered directory, `*.log.gz` files are listed with the `*.log` files, under the same rules: no hidden names or directory-entry links, the same 10,000-entry scan and 1000-file listing limits shared by both kinds. Other `.gz` files are not listed.
- A registered file is read as gzip when its name ends in `.gz`, whatever comes before; otherwise as text. The kind follows the name, so a listing never opens a file to tell it apart; it reads only the trailer of a recent archive (below). A read checks the gzip header and reports a file that is not gzip (see below).
- `ListLogFiles` adds `compressed="true"` to the `log-file` of an archive (`"compressed": true` in JSON; absent for text files). `size` remains the size on disk. An archive last modified in the last 32 days also has `reported-size` (`reportedSize` in JSON): the uncompressed size from its gzip trailer (`ISIZE`), read from its last four bytes without decompressing it, when the file starts like gzip and the value is plausible (at least its size on disk less the smallest gzip overhead, at most 1032 times it). As in a read, it is a hint: the size modulo 4 GiB of the last member, exact for the single-member archives under 4 GiB that Logback writes. `ArchiveSizes` keeps the values in memory, at most 4096, by path, size and time last modified, so an archive is read once while it does not change. Older archives are not opened.
- Selector: an archive is grouped by the date in its name, like a text file; `f:log-date` already finds the date in `app.2026-12-01.0.log.gz`. An undated archive, such as `app.1.log.gz` from a fixed-window policy, is not a current file: it is listed in its own group after the dated groups, and is never selected by default. Each option shows its size on disk and that it is compressed. The key metrics keep summing sizes on disk, and say so.

### Reads

`GetLogEntries` reads an archive by decompressing it from its start as a stream, with the same splitting, line-length limit and UTF-8 decoding as text files (`LogTail`). Positions and cursors count uncompressed bytes. Since every read starts at the beginning of the archive, line numbers (`n`) are always known.

- **Tail (no cursor):** the last lines before the end of the archive, or before where reading stopped.
- **Earlier lines (`before`):** decompress from the start up to the cursor's position and keep the last lines before it. The identity check works as it does for text files: a cursor of a replaced archive gives `reset="true"` and the tail.
- **New lines (`cursor`):** do not apply. An archive does not change, so the response has no `cursor`, a `cursor` parameter is ignored, and the page shows no "Show new lines" form.
- **Lines kept:** at most the requested lines (up to 5000), and at most 4 MiB of their bytes; the oldest lines are dropped first. This matches the bound on a text read, where the window is 4 MiB.
- **Work:** each read stops after 128 MiB of decompressed output or 16 MiB of compressed input, whichever comes first. The output limit stops a small file from expanding without limit. The input limit bounds the work on archives that produce little or no output, such as many empty gzip members. At typical log compression ratios the output limit is reached first; stopping takes about a second at most. Reads count towards `LogReads` like text reads. These limits are constants, not configuration, and nothing decompressed is kept between requests or written to disk.

The `log` element gains these attributes for an archive:

| Attribute | Meaning |
| --- | --- |
| `compressed` | `true`. |
| `size` | Size on disk, as for text files. |
| `uncompressed-size` | The exact uncompressed size, when the read reached the end of the archive. |
| `reported-size` | When the read stopped at a limit (`output-limit` or `input-limit`): the uncompressed size from the gzip trailer (`ISIZE`), only if it is larger than the bytes decompressed. It is a hint, not a measurement: it holds the size modulo 4 GiB, of the last gzip member only. |
| `stopped` | Absent when the archive was read to its end; otherwise why reading stopped: `output-limit`, `input-limit`, `ends-early` (the archive ends before its trailer: it may still be being compressed, or it was cut short), or `invalid` (not gzip, or a corrupt stream or checksum). |
| `read` | The uncompressed bytes decompressed by this read. |

When reading stops, the lines decompressed so far are still returned. The page then says that the lines shown end at line *n* and not at the end of the archive, and why. With `invalid` and no lines, the page says that the file cannot be read as gzip. Each member's checksum and length (CRC-32 and `ISIZE`) are checked when the read reaches the member's end. Bytes after the last member that do not start another are ignored, as `gzip` does. In JSON, the same fields are written, with hyphenated names in camel case (`uncompressedSize`, `reportedSize`), as Berlioz writes them.

`GzipReader` decompresses with `Inflater` rather than `GZIPInputStream`, which reads the next member by calling itself (an archive of many empty members overflows the stack before the input limit applies) and does not tell a file cut short from a corrupt one.

### Pages

- `logs.xsl`: for a compressed log, it shows that the file is an archive read from its start, does not render `#follow-log`, and shows the stop reason and sizes above the lines. "Show earlier lines" works as before. Every line is numbered, so the note that line numbers are unavailable for large files does not apply.
- `bzadmin-logs.js`: `fetchLines` no longer requires `#follow-log` in a response, only `pre.rawlog`. When it drops lines, the page updates the `before` cursor only, since an archive has no follow cursor.

### Security

The read is still confined to listed files, opened by ID or exact name, without following directory-entry links. Decompression is bounded on input and output. No temporary files or caches are used. Reads have no side effects. Decompressed text gets the same line-length limits and escaping as text files.

### Tests

- `LogTail`: tail and earlier lines of a small archive, with line numbers; multi-member archives; CRLF lines and an over-long line; the output limit, using a highly compressible archive that expands past it; the input limit, using an archive of many empty members; `ends-early` for a cut-short archive, with the lines before the cut; `invalid` for a file that is not gzip and for a bad checksum; `reported-size` only when it is larger than the bytes read; the 4 MiB limit on lines kept.
- `LogFiles` / `ListLogFiles`: `*.log.gz` is listed and `compressed` is reported; other `.gz` files, hidden archives and links to archives are not listed; registered `.gz` files are read as gzip.
- `GetLogEntries` via `AdminOperationsTest`: `compressed`, no `cursor`, `stopped`, and the `before` cursor.
- `LogsXsltTest`: grouping of dated and undated archives, no follow form, the stop messages.
- `CompressedLogTailTest` covers the `LogTail` cases above; `AdminOperationsTest` reads a 200 MB archive to the output limit.
- `devLogSamples` adds a dated `.log.gz` archive and a cut-short one to the development host.

## Size by day

Since 0.14.2.

The Files view shows how the sizes of the listed files compare across the dates in their names, so that unusual days stand out. It shows the size of each day's files as they are now, not the amount logged on that day: size-based rolling can split one day across files, a file can be copied, truncated or removed after the day it names, and archives are compressed. The popover of its heading says so in those words.

### Days

- A file belongs to a day when its name has a daily date (`f:log-date` gives `yyyy-mm-dd`), as in the selector, that is a valid date (`f:log-day`; `2026-02-30` is not). The time last modified is not used.
- The size of a day is the sum of the sizes of its files, from every listed directory and registered file: `app.2026-12-01.0.log` and `app.2026-12-01.1.log` count as one day. An archive counts at its `reported-size`, so that it compares with text files, or else at its size on disk (see [compressed log files](#compressed-log-files)); the days that include an archive at its size on disk are marked.
- Files without a daily date are kept out of the bars and summarized beside them, with their number and total size: current files (undated, not archives), monthly files (`yyyy-mm`), undated archives and, if any, files whose date is not a valid day. Current files are named, up to five, since there are few and one is usually the live log.
- The bars cover the last 30 calendar days, to `today` from `ListLogFiles` (the date in the server's zone, in which files are rotated and named), or to the latest day with a file if it is later or `today` is missing. Ending on today shows logging that stopped. A day without a file has an empty slot labeled "No file", not a zero-height bar, so a gap is visible. Files dated earlier are summarized in a sentence with their number, total size and earliest date. 30 days fits hosts that keep files for a short time, and the bars stay wide enough to read.
- The section is shown when a listed file has a daily date, even when none is in the range: 30 empty slots say that logging stopped.
- A truncated directory listing (more than 1000 files) gives only the days of the files listed, and the section says so, as the key metrics do.

### Display

- A panel of its own (`#log-days`) between the file selector and the table of files (`#log-content`), headed "Size of files by date in their name". When a file is shown in `#log-content`, `bzadmin-logs.js` removes it, as the table is replaced; without script, the file opens on its own page, which has no chart.
- The explanation is in a popover of an info button in the heading: what the sizes are, the 30 days, and how archives count.
- `<bar-chart>`, a new component in the manner of `<donut-chart>`, renders one bar per day from its `values` (empty for a day without a file), `labels` and `counts` (files per day) attributes and `marked`, the days that include an archive at its size on disk, which get a second fill and a legend entry from `marked-label`: "Includes archives at their size on disk". Bars are scaled to the largest day shown, whose size is the only value label, above the bars; the first and last dates are shown under the axis. Pointing at a slot, or tapping or clicking it, shows a tooltip above the chart, over the slot, with the day of the week and the date, the size and the number of files, or "No file" (`lib/bars.js`): `Tue 2026-12-01: 842.3 KB, 2 files`; it shows at once, unlike an SVG `<title>`, and works on touch screens. A tap or click elsewhere, or Escape, hides it. It is for the eyes only: the essentials under the bars describe the chart to assistive technology. The SVG uses attributes and classes, not `style`, to fit the CSP; its colours are `--chart-bar` and `--chart-bar-marked`.
- The chart is for patterns and oddities, not exact figures, which the table of files gives. The essentials are listed under the bars in one row (`#log-days-description`, a `<dl>`), which is the description of the chart (`role="img"`, `aria-describedby`); without script, it is all there is: **Range** (the first and last days), **Average** (of the days with files), **Largest** (its size and date) and **No file** (the days without a file, as runs such as `2026-11-11 to 2026-11-30`, at most four, then how many other days; "None" when every day has a file). Average and Largest are left out when no day has a file.
- The key metrics of the Files view do not change.

### Scope

All of this is computed in `logs.xsl` from the output of `ListLogFiles`, which adds `today` and the `reported-size` of recent archives for it. The dates come from names, so a host whose file names have no daily date sees no bars. Archives last modified more than 32 days ago, which are older than the range unless they were copied, are not opened and count at their size on disk.

### Tests

- `LogsXsltTest`: days summed across indexed names and directories, archives at their reported size; days whose date is not valid kept out; an empty slot for a day without a file; the 30 days to today, or to the latest day without `today`, and the summary of earlier files; days with archives at their size on disk marked; the essentials: range, average, largest day and runs of days without a file; the explanation in a popover; no table; current, monthly and undated-archive files kept out of the bars and summarized; a section for a single day, none without a daily date; the note on a truncated listing.
- `ArchiveSizesTest`: the size from the trailer; no size for a file that is not gzip, is cut short or too small, or is not an archive; the size kept until the file changes.
- `bars.test.js`: the values of the slots, empty ones without a file, and their tooltips, with the day of the week.
- The development host's `devLogSamples` already writes dated text files and archives, enough to check the chart by eye.

## Request logs

Since 0.14.2.

The Requests view (`/bzadmin/logs/requests`) analyses one listed log file as a request log: counts of the requests by status, client address, User Agent (as a string and by group) and hour, and a table of the most recent requests, each narrowed by the same filters. It reads the file the way the Files view does, by ID and within bounds, and keeps nothing between requests.

### Formats

A line is recognized in one of two formats, tried on every line, so a file may mix them:

| Format | Pattern (Jetty `CustomRequestLog`) | Example |
| --- | --- | --- |
| Extended NCSA | `%{client}a - %u %t "%r" %s %O "%{Referer}i" "%{User-Agent}i"` | `203.0.113.7 - - [10/Dec/2026:07:56:24 +0000] "GET /home.html HTTP/1.1" 200 5123 "https://example.org/" "Mozilla/5.0 …"` |
| NCSA | `%{client}a - %u %t "%r" %s %O` | `203.0.113.7 - alice [10/Dec/2026:07:56:24 +0000] "GET /home.html HTTP/1.1" 200 5123` |

- Extended NCSA is the default of Jetty 10, 11 and 12 (`CustomRequestLog.EXTENDED_NCSA_FORMAT`) and the shape of Jetty 9's `NCSARequestLog` with `extended`, Tomcat's `combined` pattern and Apache's `combined` format. NCSA is Jetty's `NCSA_FORMAT` and the `common` pattern of Tomcat and Apache.
- Fields after the last field of a format are ignored, so Jetty 9's optional latency and cookies still parse. A server name before the address (Jetty 9's `logServer`) does not.
- Fields: the client address, the user (`-` for none; Jetty's second field, `-`, is read as any token), the time `[dd/MMM/yyyy:HH:mm:ss Z]` with its offset (GMT by Jetty's default), the request line, the status, the bytes sent (a number, or `-` for none), and in the extended format the referrer and User Agent (`-` for none). Quoted fields may hold `\"` and `\\` escapes, as Tomcat and Apache write them; a quote ends a field only before a space or the end of the line, so an unescaped quote inside a field does not end it early.
- The request line is split into method, target and protocol when it starts with a method (letters) and a space and ends with a space and `HTTP/…`; the target is everything between, spaces included. Otherwise, for example for an invalid request that Jetty logged as received, the whole line is the target and the method and protocol are absent.
- A line that matches neither format is counted as unrecognized and is not otherwise used. The first five unrecognized lines are returned, cut at 256 characters, so that a format can be identified.
- Custom patterns, and `berlioz.admin` properties to declare them, are outside this version.

The bytes are as the server logged them. Jetty's `%O` counts the whole response, headers included; the `common` and `combined` formats of Tomcat and Apache use `%b`, the body alone. The lines look the same, so the page cannot tell which it has, and says so in general terms where it shows bytes.

Behind a proxy, the address logged is the proxy's unless the container applies the forwarded headers before it logs the request:

- **Jetty:** a `ForwardedRequestCustomizer` on the connector's `HttpConfiguration`, which the `http-forwarded` module adds. `%{client}a` is then the forwarded client.
- **Tomcat:** a `RemoteIpValve`, and `requestAttributesEnabled="true"` on the `AccessLogValve`: the valve restores the proxy's address once the request is processed, before the access log is written, so the access log uses the forwarded one only from the request attributes the valve sets.

A webapp cannot read the container's configuration, so the page only infers it from the log. Without an `ip` filter, when more than half of the requests come from one loopback, private or link-local address (`127.0.0.0/8`, `10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`, `169.254.0.0/16`, `100.64.0.0/10`, `::1`, `fc00::/7`, `fe80::/10`), `GetRequestLog` writes it as `proxy` on `addresses`, and the Clients panel names it with both settings. Otherwise it says nothing: a log of many public addresses needs no note. The address may also be that of an internal client, so the note says "if it is a proxy's".

### Files

- Any listed file can be analysed: a request log is not told apart by its name, and the listing never opens files. A file with no recognized line gives a result that says so.
- Jetty's file names, `yyyy_mm_dd.request.log`, end in `.log`, and their dates are recognized by `f:log-date`, so they are listed and grouped like other log files once the host registers their directory in `berlioz.admin.logs`. Logback discovery does not find them, unless they are in the directory of a file appender; the [configuration reference](../reference/configuration.md) gives an example.
- In the Files view, a file whose name contains `request` or `access` (any case) has an "Analyse requests" button, at the right of its name, that links to its Requests view. The Requests view's own file selector lists only those files, unless "Show all log files" is checked (`all=true`, which the page reloads the selector with, without analysing): it is checked when no file has such a name, or when the file selected has not. Tomcat's default `server.xml` configures its `AccessLogValve` to write `localhost_access_log.yyyy-mm-dd.txt`: such a file is not listed unless its `suffix` is `.log`.
- Without `id` or `name`, `GetRequestLog` reads nothing and writes `<no-log reason="no-file"/>` with a 200, and the view shows the selector only: an analysis reads up to 128 MiB by default, so it starts only when asked.

### Reads

- **Limit:** 128 MiB by default. The global property `berlioz.admin.logs.analysis-limit` sets it in MiB, from 1 to 1024: a number out of range is brought within it and any other value is ignored, each reported once in the log. It is read for each analysis, so a reload of the configuration applies at once. The limit bounds time and I/O; memory is bounded by the counts and rows kept, whatever the limit.
- **Text files:** the last bytes up to the limit, starting at the first line that begins in that range; the whole file when it is smaller. The end is the size when the file was opened, so lines being written are not counted.
- **Archives:** decompressed from their start, up to the limit of text and the same limit of compressed data (an archive can be long without giving any text), with the same `stopped` reasons.
- Lines are split at line feeds, without a carriage return before one, decoded as UTF-8 (malformed bytes replaced) and cut at 8192 characters, as in `LogTail`. A line that was cut is unrecognized. A last line without a line feed is being written: it is not counted in a text file; in an archive it is complete.
- Line numbers are known when reading began at the start of the file, as for archives.
- An analysis takes a `LogReads` permit, like a read of lines, and answers `busy` (503) when none is free within its wait. At most 2 of the 4 reads at the same time are analyses, so that long ones leave reads for the Files view.
- `limit` and `limit-max` give the limit and the largest one, in bytes. When the limit stopped the read, the page names the property, or says that no more can be read.
- The result says what was covered: the bytes read, the size, whether the read began after the start of the file (`partial`), why it stopped, the number of lines, recognized and not, and the times of the first and last requests read. The page says when the counts cover only part of the file, and which part.
- Every count covers all the lines read that match the filters, not only the rows returned.

128 MiB is about 500,000 lines of extended NCSA at typical lengths, a day of a busy application. Larger files are analysed in their last part, or for archives their first, unless the host raises the limit; reading across files or periods is a later step. The time grows with the size: on an Apple M4 Pro, 1.2 s for 128 MiB and 4.6 s for 512 MiB. The lines read can also hold more than the 10,000 values that a grouping tracks (see [Counts](#counts)).

### Filters

Parameters of `GetRequestLog`, kept in the page's address, apply to the counts and the rows. A line must match every filter given.

| Parameter | Matches | Example |
| --- | --- | --- |
| `status` | Status codes or classes, comma-separated, at most 16 | `404`, `4xx,500` |
| `ip` | A client address, or a CIDR range of IPv4 or IPv6 addresses; an address must be in it | `203.0.113.7`, `203.0.113.0/24`, `2001:db8::/48` |
| `agent` | Text in the User Agent, ignoring case, at most 256 characters; a line without a User Agent does not match | `bot` |
| `agent-group` | The group of the User Agent (see Counts), ignoring case, at most 256 characters; a line without a User Agent does not match | `Chrome 120 on macOS`, `Googlebot` |
| `method` | Methods, comma-separated, ignoring case, at most 16 (256 characters in all); each is letters, as the method of a request line, or `-`, which matches a request line without a method | `POST`, `GET,HEAD`, `-` |
| `hour` | The hour of the request in the server's zone, the zone of the hours counted, from 0 to 23 (one or two digits), on any day; a request whose time does not parse does not match | `9`, `14` |
| `path` | The path of the target: the target up to its first `?`, as logged. Exact match, case-sensitive; a `*` at its end matches every path that starts with the text, a `*` at its start every path that ends with it, and both every path that contains it. At most 1024 characters | `/index.html`, `/wp-admin/*`, `*.php`, `*login*` |
| `referer-host` | The host of the referrer (see Counts), ignoring case, at most 256 characters; `-` matches the requests without a referrer. A line without a referrer field (NCSA) does not match | `www.google.com`, `-` |
| `referer` | The referrer as logged, with its query. Exact match, case-sensitive; a `*` at its end, its start or both matches as for `path`; `-` matches the requests without a referrer. At most 1024 characters. A line without a referrer field (NCSA) does not match | `https://example.org/*`, `-` |

A blank parameter is no filter. A status filter is valid with codes of three digits or classes from `1xx` to `9xx`; an address filter with an address or a range whose prefix fits the address, an IPv4-mapped IPv6 range (`::ffff:192.0.2.0/120`) being the IPv4 range. Addresses are read as literals, never resolved as names. Paths are compared without percent-decoding and without normalizing `//`, `.` or `..`, so a probe stays as it was sent: `/%2e%2e/etc/passwd` is not `/../etc/passwd`. A target that is not a path, such as `*`, an absolute URL or a whole invalid request line, is compared as text, and the filter applies to the target as read, before it is cut for the rows. Only a `*` at the start or the end is a wildcard. There is no separate filter by file extension: `*.php` is one, and as the path is compared as logged, a path parameter after the extension (`/a.html;jsessionid=…`) needs `*.html*`. The hour filter matches that hour on every day read, not only on the day the chart shows: the requests of other days are counted in `outside`, as without it. On a day when clocks go back, it matches both occurrences of the hour repeated. It is written without its leading zero (`hour="9"`). A view by minute of one hour was considered and left out: one hour is a fine enough selection for a day of requests. An invalid filter is not ignored: the response is `no-log` with `reason="invalid-filter"` (400), naming the parameter, so the page never shows unfiltered counts as filtered ones. The counts by address range give the CIDR of each range, so a range can be selected as a filter from the page.

### Counts

| Count | Grouped by | Kept |
| --- | --- | --- |
| Status | Status code, and its class (`2xx`…) | All |
| Address ranges | IPv4 `/24`, IPv6 `/48` | The 50 largest, then Other |
| Addresses | The address as logged, cut at 256 characters | The 100 largest, then Other |
| User Agents | The full string, cut at 512 characters; none as `-`; only the lines in the extended format | The 100 largest, then Other |
| User Agent groups | The group of the full string (below), with its `kind`; none as `-` | The 100 largest, then Other |
| Paths | The path of the target, without its query, cut at 512 characters | The 100 largest, then Other |
| Directories | The path up to the end of its first segment: `/wp-admin/` for `/wp-admin/login.php`. A path without a second `/` is grouped as `/`. Targets that do not start with `/` are counted in `not-path`, outside the directories and their Other | The 50 largest, then Other |
| Methods | The method as logged, cut at 256 characters. A request line without a method is counted as `-` | The 100 largest, then Other |
| Referrers | The referrer as logged, cut at 512 characters; none as `-`; only the lines in the extended format | The 100 largest, then Other |
| Referrer hosts | The host of a referrer with an authority (`scheme://host…`), in lower case, without user information or port: `www.google.com` for `https://www.Google.com:443/search?q=x`, an IPv6 address in brackets; none as `-`. An empty referrer (`""`) is counted in `empty` and any other referrer that is not such a URL in `not-url`, both outside the hosts and their Other | The 100 largest, then Other |
| Hours | The local hour of the request in the time zone of the server (the JVM default), whatever the offset logged | The 24 hours of one day, from midnight: the date in the file name when the file has requests on that day, otherwise the day of the last request |

- Leading values are ordered by count, then by value. The page shows the first 10 of each and the others on demand, so the limits returned are larger than the tables shown: the values tracked are already counted, and showing more reads nothing again. Each grouping, and the hours, tracks at most 10,000 distinct values. A value first seen after that is counted only in Other, and the grouping is marked `overflow="true"`: its leading entries are then lower bounds. The page says so.
- Directories are to paths what address ranges are to addresses. Scanners request many distinct paths, so Paths often overflows on public sites.
- A client address that is not a valid IPv4 or IPv6 address, for example a host name when Jetty resolves names, is counted under its own text in Addresses and in `not-ip` of the ranges, outside the ranges and their Other. An IPv4-mapped IPv6 address is counted as the IPv4 address in its range.
- An address, a range or a row whose address is not public has a `scope`: `loopback` (`127.0.0.0/8`, `::1`), `private` (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`, `fc00::/7`), `link-local` (`169.254.0.0/16`, `fe80::/10`) or `shared` (`100.64.0.0/10`, carrier-grade NAT and overlay networks such as Tailscale), from `IpAddress.scope()`, which `isInternal()` uses. The ranges counted (`/24`, `/48`) each fall within one scope, except `::/48`, whose only address a client connects from is `::1`: loopback. No other network is known as internal: a range is filtered with `ip`.
- The address of the administrator viewing the page is marked `self="true"` in Addresses (from `AdminGuard.forwarding`, compared as addresses), only when the last request of the file is of today in the server's zone, since an address seen on another day may have been someone else's. It is not marked when the container did not apply the forwarded headers (`applied` false), nor when it is the `proxy` address: it is then a proxy's.
- User Agent groups come from `AgentGroup`, a set of rules on the tokens that browsers and robots commonly send, not a database of User Agents, so that the module keeps no dependency beyond Berlioz (Browscap and similar libraries ship large data files that need updates). In order: known robots by a token (`Googlebot`, `Bingbot`, `ClaudeBot`, `Facebook`, `UptimeRobot`…), kind `bot`; known tools and libraries (`curl`, `Wget`, `Python Requests`, `Java`, `Headless Chrome`…), kind `tool`; other robots, named by a product ending in `bot`, `spider` or `crawler` followed by `/`, or with a link (`+http`), kind `bot` (`Other bot` without a name); browsers by name, major version and system (`Chrome 120 on macOS`, `Safari 18 on iOS`, `Edge 131 on Windows`), kind `browser`; others by their first product (`MyApp`), `Other browser` for `Mozilla/…` alone, kind `other`. A string that claims to be a browser is grouped as that browser. Since Chrome's reduced User Agent, browser versions are major versions and systems carry no version. The groups of the strings met are cached, 4096 at most, for an analysis.
- A request whose time does not parse is counted everywhere but in the hours, and its row has no time.
- The requests on other days than the one shown, and those of hours not tracked, are counted together in `outside`.
- Every time in the output (`first`, `last`, the time of each row, the hours) is in the server's zone, the same instant as logged, so that the period, the hours and the rows read one clock. The server's zone is used because log files are rotated and named at its midnight, while Jetty logs times in UTC by default. A date in the file name is a year, month and day separated by `-` or `_` (`2026_12_09.request.log`); a month alone is not a day. On a day when clocks change, the hour skipped has no request and the hour repeated counts both.

### Rows

- The most recent matching requests, in the order of the file: `rows` of them, 1000 by default, at most 10,000. Their text is limited to 4 Mi characters in all, counting their fields and 64 for the fixed ones: the oldest rows are dropped first, and the response says how many were kept and how many were `dropped` for that limit rather than their number.
- Each row has the line number when it is known (as for line reads), the client address, the user, the time, the method, the target, the protocol, the status, the bytes, and in the extended format the referrer and User Agent. The target is cut at 2048 characters, the referrer at 1024, the User Agent at 512, and the address, user, method and protocol at 256. A cut value ends with `…`, and `cut` lists the fields cut among the address, user, target, referrer and User Agent. A row keeps only these values, never the line.
- With typical lines of 250 to 400 bytes, 10,000 rows stay within the 4 MiB, and the table is about 70,000 cells. The page renders 1000 rows by default and offers 5000 and 10,000. A client that wants more uses the JSON of the generator over several files, not a larger limit.

### Output

`GetRequestLog`, in a new service `bzadmin-logs-requests` (`/bzadmin/logs/requests`, `GET`), with the `id` or `name` parameters of `GetLogEntries`:

```xml
<request-log id="0123456789abcdef" name="2026_12_09.request.log" size="73400320"
             read="73400320" partial="false" limit="134217728" limit-max="1073741824" lines="268114" recognized="268110" unrecognized="4"
             matched="1250" first="2026-12-09T00:00:02Z" last="2026-12-09T23:59:58Z">
  <filter status="4xx" ip="203.0.113.0/24"/>
  <formats><format name="extended-ncsa" count="268107"/><format name="ncsa" count="3"/></formats>
  <unrecognized-line n="1">2026-12-09 00:00:01.003:INFO:oejs.Server:main: Started</unrecognized-line>
  <statuses><status code="403" class="4xx" count="47"/><status code="404" class="4xx" count="1203"/></statuses>
  <ranges not-ip="0" overflow="false"><range count="1250" cidr="203.0.113.0/24"/></ranges>
  <addresses overflow="false"><address count="1100" ip="203.0.113.7"/><other count="150" values="31"/></addresses>
  <agents overflow="false"><agent count="900">Mozilla/5.0 …</agent><agent count="350">-</agent></agents>
  <agent-groups overflow="false"><agent-group count="900" kind="browser" name="Chrome 120 on macOS"/>
    <agent-group count="350" kind="none" name="-"/></agent-groups>
  <paths overflow="false"><path count="1203">/missing.html</path><other count="47" values="12"/></paths>
  <directories not-path="0" overflow="false"><directory count="1250">/</directory></directories>
  <methods overflow="false"><method count="1180">GET</method><method count="70">HEAD</method></methods>
  <referers overflow="false"><referer count="700">-</referer><referer count="550">https://www.google.com/</referer></referers>
  <referer-hosts empty="0" not-url="0" overflow="false"><referer-host count="700" host="-"/><referer-host count="550" host="www.google.com"/></referer-hosts>
  <hours zone="Australia/Sydney" day="2026-12-09" offset="+11:00" outside="0">
    <hour start="2026-12-09T00:00:00+11:00" count="41" count-2xx="38" count-3xx="1" count-4xx="2" count-5xx="0"/>…</hours>
  <rows requested="1000" kept="1000" dropped="0">
    <row n="268100" ip="203.0.113.7" user="-" time="2026-12-09T23:59:41Z" method="GET"
         target="/missing.html" protocol="HTTP/1.1" status="404" bytes="312"
         referer="-" agent="Mozilla/5.0 …"/>
  </rows>
</request-log>
```

- `formats` has the recognized lines in each format found, whatever the filters, the most common first; they add up to `recognized`. A file normally has one format: a few lines in another are usually a change of configuration, or extended lines whose referrer or User Agent is malformed, which are read as NCSA. The page shows the most common, and how many lines are in another.
- Statuses are in the order of their codes; the other groupings in the order of their counts. Archives add `compressed`, `stopped`, `uncompressed-size` and `reported-size`, as `log` does. `partial="true"` gives the position where the read began as `from`.
- `other` gives the count and number of distinct values grouped there. `values` is absent after an overflow, when it is not known.
- Absent values are left out, not written as zero: `bytes` for `-`, `first` and `last` when no time parsed.
- JSON has the same fields, in camel case where hyphenated (`notIp`, `notPath`, `notUrl`, `uncompressedSize`). Each grouping, `hours` and `rows` is an object whose `values` array holds its entries, and the unrecognized lines are the array `unrecognizedLines`; an entry's text, such as a User Agent, is its `text`.
- Errors, as `no-log`: not found (404), `busy` (503), and `invalid-filter` (400) with `parameter`; without a file, `no-file` (200).

### Page

- The Requests view of the Logs page, a tab after Files, at `/bzadmin/logs/requests?id=…` (service `bzadmin-logs-requests`, with `ListLogFiles` for the selector): the file selector (with the explanation of the view in an information popover), the filters form (Clear removes the filters and analyses the file again; the number of rows is kept from the address, without a control; the Path field has a placeholder, `/wp-admin/* or *.php`, and a hidden hint for the query and the `*`), the key metrics, at most four (requests matched of recognized; the most common format, with the lines unrecognized or in another format in its detail, never a warning: the lines not recognized are listed under the key metrics; time span; coverage), then the counts and the rows.
- Status has a `<donut-chart>` with the requests that match in its hole (`center`, `center-label`), of the classes `2xx` to `5xx`, then the other classes together, beside a table of the codes with their class. Each class keeps its colour whatever the counts or filters, and the table names it, so the colour is never the only key. The colours are a categorical palette checked for colour-vision deficiency in light and dark mode. When every status is in one class from `2xx` to `5xx`, as with the filter `4xx` or `401,403`, the chart shows the codes instead: the most common first, in shades of the colour of the class faded into the surface (`color-mix`), at most six slices, the sixth the other codes of the class together ("Other 4xx"); the key of each code in the table is the shade of its slice. Shades are told apart by lightness only, so the table, sorted the same way, stays the key.
- Hours are a `<bar-chart unit="requests">`, which shows counts rather than sizes and an hour without requests at the baseline, with the hour under each bar (`ticks`), the day and time zone in short above it (`2026-12-09 · Australia/Sydney (UTC+11:00)`), and a table of the same hours with their counts by class in a `<details>`. Each bar is a stack of the status classes (`series`, `stacks`), from 5xx at the bottom to 2xx, in the colours of the status chart, then the other classes in grey when there are some, with a legend. A switch (two radio buttons, without script) shows the chart on a linear or a log scale (`scale="log"`, two charts): on the log scale the boundaries of a stack are `log(1 + running total)`, so that a few errors among many requests stand out. The chart takes half the width beside the other counts. Each hour with requests selects its hour: the chart's `links` (one URL per bar, `-` for an hour without requests) make a click on its bar, or its hour under it, show only that hour; on a touch screen, the first tap shows the tooltip and a second tap on the same bar selects it. The tooltip says so ("Click to show only this hour", from `link-action`). Those links are for pointers: they are inside the image and out of the tab order, and the table of the hours has the same links, its hours being links, in the tab order.
- Address ranges, addresses and User Agents are tables with their count and share, without charts: their leading values change with the filters, so colours by rank would not identify them. Addresses and address ranges share one Clients panel, with a switch (two radio buttons) that shows one table or the other, addresses first; it works without script, and its choice is not kept when the view is reloaded. The User Agents panel has the same switch between groups, shown first, and strings; a group of kind `bot` or `tool` is tagged with its kind.
- The form has the filters that are typed in its main row: Status, Client address or range and User Agent contains, then Clear and Analyse. The filters usually set from a link of the counts, Method, Path, User Agent group, Hour, Referrer host and Referrer (a `<select>`: "All day", then `00:00–01:00` to `23:00–24:00`; Clear resets it), are in a "More filters" `<details>` on a row of its own after the buttons, so that the order of the fields is that of the page. Each filter takes a quarter of the width (half on narrow screens), the buttons the last quarter of the main row, and the file selector three quarters of it. The filters in effect are pills in the colour of a button. It is open when one of them is set, and its summary then says how many ("More filters (1 set)"). Each filter keeps a real field, so the form needs no hidden inputs, and Analyse keeps every filter, with or without script.
- The Status panel has a switch, Status (shown first) and Method, with the same two radio buttons and no script; without methods (an empty result), there is no switch. Methods are a table with their count and share, without a chart: methods have no fixed colours, and a few values need none.
- Paths have their own panel, with the same switch: Paths, shown first, and Directories. With a status filter, such as `status=404`, the panel shows the most requested missing paths.
- Referrers have their own panel after Paths, with the same switch: Hosts, shown first, and URLs (the referrers as logged). The hosts include the site's own, which the generator cannot tell apart. With a status filter, such as `status=404`, the panel shows the pages that link to missing ones. A log in the NCSA format has no referrers, and no panel.
- A table of counts with more values than it shows has a switch under it, "Show the top *n*", that shows the others with CSS (`:has()`), without script. Each state has its own Other row: while the values are hidden, it counts them with the generator's Other, so that the shares add up to 100% either way. Sorting keeps the hidden values hidden, so the values shown are always the largest.
- Values in the tables link to the same view with that value added as a filter (`status` with a code or class, `ip` with a range's CIDR or an address, `agent` with the string, its first 256 characters when longer, `agent-group` with a group, `path` with a path, its start and `*` when it was cut, or a directory and `*`, `method` with a method, `-` included, `hour` with an hour of the chart or of its table, `referer-host` with a host, `-` included, `referer` with a referrer, `-` included, its start and `*` when it was cut), so filters can be added without typing them. `-`, addresses that are names and the directory `/` are not links: no filter selects only the paths at the root.
- The filters in effect are a list under the key metrics, labelled "Filtered by", in the order of the generator: each item has the name of the filter, its value in `<code>`, and a link that removes it (an icon, with "Remove this filter" as its title and "Remove the *name* filter" as hidden text). The link is the same view without that filter, the others and the number of rows kept (`f:request-url` with an empty value), so it works without script, and with script it is shown in place like the other links. With more than one filter, "Show every request" after the list removes them all; with one, its remove link does. The list is a `<ul role="list">`, since Safari drops the semantics of a list without markers, laid out as a flex box rather than with `display: contents`, which may drop them too.
- Rows are in a `<sortable-table>`, most recent first, with the time, client (and user), request (its query, from `?`, in the muted colour of secondary text), status and bytes as columns. The referrer and User Agent are in the row's tooltip, and a switch shows them as columns with CSS (`:has()`), without script.
- The filters form works without script, as a `GET` form. With script, `bzadmin-logs.js` replaces `#request-log-view` in place, puts the file and filters in the address (`history.pushState`, without blank filters or the default number of rows) and shows the analysis again on Back and Forward. A response that is not OK (an invalid filter, a file gone, too many reads) is opened as a page, which explains it.

- In Addresses and Ranges, a value with a `scope` is muted, with its scope as a hollow tag after it; the administrator's own address has a "you" tag. Each valid address has a copy button (an icon, shown on the row under the pointer or when focused, always on touch screens), so that it can be looked up elsewhere: the page links to no geolocation or lookup service, which would send the address to a third party. In Paths, each path not cut at its limit has the same button, which copies its URL on this host (the page's origin followed by the path as logged, without its query), so that a developer can try it. In the rows, an address with a `scope` is muted, with its scope as the cell's tooltip.

### Privacy and security

- Client addresses, users, targets with query strings, referrers and User Agents can identify people. They are shown in full to administrators with `VIEW`, as the lines of the file are in the Files view, and responses are not cached. They are not logged, and the server keeps nothing after the response.
- Values from the file are escaped as text. The links that add a filter encode the value as a parameter.
- The work of a request is bounded by the read, the grouping limits and the 4 MiB of rows. Filter parameters have fixed limits. Reads have no side effects.

### Tests

- `RequestLineTest`: both formats, the extra trailing fields of Jetty 9, escaped quotes, `-` fields, a request line that is not three parts, an offset other than GMT, times that do not parse, lines in neither format.
- `AnalysisLimitTest` and `LogReadsTest`: the values of the limit, the analyses at the same time and the reads left for lines. `ConfigReloadTest`: the limit after a reload, exceeded by a file.
- `AgentGroupTest`: browsers, systems and versions, known and other robots, a phone model ending in `bot`, tools, other products, no User Agent, the cache.
- `RequestFilterTest`: IPv4, IPv6 and mapped addresses and their ranges, names that are not addresses; filters by code and class, address and range, User Agent, group of User Agent, path (exact, with `*` at its end, its start or both, queries ignored, case, percent-encoding kept, targets that are not paths), referrer (exact, with `*`, `-`, lines without one) and its host (schemes, ports, user information, IPv6, values that are not URLs), method (lists, case, `-`), hour (in a zone, on any day, untimed requests, the hour repeated when clocks go back), together; invalid filters.
- `RequestScanTest`: counts and rows of a file, paths and directories with `not-path`, methods, referrers and their hosts with `empty` and `not-url`, Other and the 10,000-value limit with `overflow`, the day of the file or of the last request in the server's zone, the hours by class of status, days when clocks change, dates in file names; reads: the last 128 MiB of a larger text file starting at a line boundary, `partial` and `from`, archives with `stopped`; the rows limits by number and by 4 MiB.
- `AdminOperationsTest`: the XML, JSON and HTML, the filters and `rows`, an archive, an invalid filter, a file not found or outside the log directory, the view without a file. `AccessPolicyTest` and `DirectInvocationTest` (through the fixture JAR) check its authorization.
- `bars.test.js`: the tooltips and largest value in requests, the stacks of the slots and their tooltips, linear and log scales, the links of the slots.
- `LogsXsltTest`: the view with and without a file, the selected file and filters in the form, filter links (paths, cut paths, directories but `/`), the filters in effect with their remove links and "Show every request" only with more than one, "More filters" closed or open with the number set, the Status and Method switch, the hour select and the links of the hours in the chart and its table, the coverage and overflow notes, the errors, the link from the Files view.
- `devRequestLogSamples` writes dated `yyyy_mm_dd.request.log` files to the development host's log directory, in both formats, one as a gzip archive, with a few unrecognized lines and IPv6 clients.

## Recent events

`LoggingBackends` isolates optional logback classes. `LogbackBackend` captures into a ring of 256 events by default, with INFO as its default threshold; threshold changes are operations. The global property `berlioz.admin.logs.recent-capacity` sets the size of the ring, from 1 to 4096 (out-of-range numbers are clamped, other values ignored, each reported once). `AdminFilter.init()` usually starts the capture before Berlioz loads its settings, so `LoggingBackends` applies the property from a Berlioz `ConfigListener`, on every load and reload, and at once if the settings are already loaded; it never reads a property before Berlioz is set up, which would load the settings early. A resize publishes the new ring before copying the most recent events into it, and a logging thread that finds the ring replaced after adding its event adds it again, so no event is lost and adding still does not lock; a slot only takes a more recent event than the one it holds. A reader may miss events while they are copied. `RecentEvent` copies bounded text (8192 characters), names (256), causes (8) and stack steps per throwable (16), avoiding retention of arbitrary logging event objects. Backend lifecycle cleanup must remove capture resources on undeploy.

The Recent view lists events most recent first; generator output stays in capture order. Under the key metrics, on the left, a short sentence says what is captured ("Events logged at INFO or above, kept in memory", `#recent-threshold-note`, replaced on Refresh and when the threshold changes), with an info popover; Refresh is on the right. The feedback on a change of threshold ("Capture threshold updated", or the error) appears after the popover button, so the controls in the panel do not move. The popover explains the capture (the logging framework and its version, the appender of the root logger, memory only, non-additive loggers) and the threshold: it does not change what the application logs, and a logger set to a finer level than the root, such as `DEBUG` under an `INFO` root, still logs those events, so they are captured. The framework and the levels of the loggers are in the Configuration view, which the popover links to. The panel holds the controls: the filters and the capture threshold, whose options are the level constants (`TRACE` to `OFF`). The capacity (`berlioz.admin.logs.recent-capacity`) is explained in a popover of the Captured key metric.

### Events over time

Since 0.14.3.

A `<bar-chart unit="events">` between the controls and the table (`#events-chart`) shows when the events were logged, by level, so that a burst of errors differs from a steady trickle.

- **Source:** `bzadmin-logs.js` draws it from the rows of the table (`event-slots.js`), so it adds no read and `GetRecentEvents` does not change. The section is rendered `hidden` and stays so without script or without events.
- **Time:** at most 60 slots, of a round length from a second to whole days, from the oldest event kept to when the events were read, by the clock and in the zone of the server (`data-now`, `data-offset`), which the note names. A quiet time since the last event is therefore visible. When earlier events were replaced in the ring (`data-captured`), the note says that the chart starts at the oldest event kept, as there may have been more before.
- **Levels:** errors at the bottom, then warnings, information, debug and trace, each always in the same colour and named in the legend and tooltips. The legend stops at the finest level shown.
- **Collapsed:** the chart is in a `<details>`, closed when the page loads, so that the table stays near the controls. The heading is its summary. Refresh and the filters keep it open or closed; the choice is not remembered between page loads.
- **Filters:** the bars count only the events that the filters show. The slots still cover every event, so the time axis does not move while typing.
- **Description:** the note under the chart gives the length of a slot and the slot with the most events; `aria-details` refers to the table, which has every event.

### Text filter

Since 0.14.2.

A text field above the table of recent events shows only the events that contain its text. It narrows what the page already shows. It is not a query, so `GetRecentEvents` and its XML and JSON do not change, and the filter adds no read to the server.

- **Match:** an event matches when its text contains the filter's text, ignoring case, with spaces at both ends trimmed and runs of white space treated as one space, in the filter and the event. The text of an event is what its row shows: the message, the throwable and its causes (class names, messages and stack trace elements), and the full names of the logger and thread, which the row shows only as a tooltip. Each of these texts is matched on its own, so a match does not span the message and the throwable. The level and the time are not matched: the table sorts by both. The text is plain: no regular expressions, wildcards or operators. An empty filter shows every event.
- **Field:** `<input type="search" id="filter-events">` with a visible label "Filter events", at most 256 characters, in the panel above the table, with the capture threshold. It filters as the user types, after a pause of 200 ms, and Escape clears it. Rows that do not match get the `hidden` attribute; their place, any open stack trace and the sort are kept. The text of each row is read when the filter applies, not copied.
- **Highlight:** the occurrences of the filter in the rows shown, in the text the row shows (the abbreviated logger, the message, the throwable), are highlighted with the CSS Custom Highlight API (`::highlight(event-filter)`), with the same rule as the match, any run of white space in the text matching a space of the filter. Ranges are set over the text nodes, so the rows are not changed, as wrapping each occurrence in `<mark>` would change them: the sort, open stack traces and Refresh are not affected, and clearing the filter removes one highlight. At most 2000 occurrences are highlighted, so that a short filter stays fast. Browsers without the API show the rows without highlight. A match in the full logger or thread name only, which the row shows as a tooltip, has nothing to highlight.
- **Count:** while the filter has text, a status line (`role="status"`) says "*n* of *m*", or "No matches". Without text it is empty. Its space is reserved, so the capture threshold and the content below do not move when it appears.
- **Refresh and threshold:** the filter applies again to the new rows after Refresh and after the capture threshold changes, so it stays in effect until cleared.
- **Key metrics:** they still count every event kept, not only those that match, as their detail "In the last *n* events" says. The status line gives the number shown.
- **Address:** the filter is kept in the address as `q` (`history.replaceState`, without a new history entry) and applied when the page loads, so a reload or a shared link shows the same events. `q` is a parameter of the page only; it does not reach the generator.
- **Without script:** the field and status line are rendered `hidden` and shown by `bzadmin-logs.js`, so there is no field that does nothing. A `q` in the address is then ignored.

The text of events is the bounded text already captured (see above), so a filter reads at most 4096 events of at most 8192 characters of message and throwable each. The filter's text is never inserted as markup: the status line sets `textContent`.

Tests: the matching rule is a function in `frontend/src/js/lib/` with its own test (`event-filter.js`: case, white space, causes and stack trace elements, the full logger and thread names, no match across texts, an empty filter, the occurrences to highlight); `LogsXsltTest` checks the field, its label and the status line, rendered hidden in the panel, and the full logger and thread names in each row.

### Warnings and errors only

Since 0.14.3.

A switch after the text filter, "Only warnings and errors" (`#filter-events-problems`), shows only the events at `WARN` or `ERROR`. Like the text filter, it narrows what the page already shows, without a read or a change to `GetRecentEvents`, and it is shown by the script only. It does not change the capture threshold: the other events are still captured, and shown again when it is cleared.

- **With the text filter:** an event must match both. Escape in the text field clears the text only.
- **Level:** read from the class of the row (`warn`, `error`), not from its text.
- **Count:** the same status line, "*n* of *m*" or "No matches".
- **Refresh, threshold and key metrics:** as for the text filter: it applies again to the new rows, and the key metrics still count every event kept.
- **Address:** kept as `level=warn`, next to `q`; a parameter of the page only. Other values are ignored.

Tests: `event-filter.test.js` covers the levels and the status line; `LogsXsltTest` the switch, its label and the class of the rows.

## Implementation and tests

Java: `overlay/src/main/java/org/pageseeder/bzadmin/log/` (archives: `GzipReader`, `LogTail.readCompressed`; request logs: `GetRequestLog`, `RequestScan`, `RequestLine`, `RequestFilter`, `IpAddress`, `RequestStats`); frontend: `frontend/src/js/pages/bzadmin-logs.js`; XSLT: `overlay/src/main/resources/META-INF/berlioz/xslt/html/bzadmin/logs.xsl`. Adapter tests run separately with logback; `NoLogbackHostTest` checks its absence. `AdminOperationsTest` covers bounded file operations. Log4j2 live capture remains future scope.
