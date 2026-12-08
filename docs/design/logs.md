# Log files and recent events

The Logs page has two sources: bounded file reads and optional live event capture. Both require the admin verdict. Logging libraries remain host dependencies; absent logback must leave the page usable with an explicit unsupported state. A third view, Configuration (`?view=config`), says whether logging is writing events: see [logging configuration](logging-configuration.md).

## File discovery and reads

`LogFiles` reads the host's `berlioz.admin.logs` property (comma-separated files/directories, relative paths based on the application data directory). When the property is absent, the optional logback adapter discovers file-appender directories. Requests select listed files by opaque ID; compatibility names are compared against allowed files, never converted into paths to open.

Directory discovery scans at most 10,000 entries per directory and lists up to 1000 recent regular `.log` files. Hidden files and directory-entry symlinks are excluded; the configured source itself may be a link. Reads recheck file identity and confinement rather than trusting client input.

The Files view selects a file with a form (`#switch-logs`) that works without script. Its options are grouped by the date in the file names, newest first, from `f:log-date` and `f:log-period` in `logs.xsl`; the listing's XML and JSON are not grouped. Undated files come first, under "Current", so the live log is selected by default; then daily files (`yyyy-mm-dd`) by month and monthly files (`yyyy-mm`) by year. A date has `-` or `_` between its parts, a year of 19xx or 20xx, a month of 01-12, and no adjoining digits. The name is used rather than the time last modified, which changes when files are copied or restored. Options are not grouped when no file is dated, and are prefixed with their directory when the files come from more than one place. The table of files is sorted by time last modified; it is replaced when a file is shown, so the form is then the only way to switch files.

`GetLogEntries`, `LogTail` and `LogCursor` implement initial tails, updates since a cursor and earlier lines before a cursor. Each read is limited to 4 MiB, defaults to 1000 lines, allows at most 5000 lines, and caps each line at 8192 characters. File identity/position in the cursor handles rotation and truncation; work never advances beyond the file size captured when opened. `LogReads` bounds concurrent reads. The UI reports truncation and supports loading earlier lines.

## Compressed log files

Since 0.14.2.

Logback's rolling policies compress archived files with gzip when their file name pattern ends in `.gz`, for example `app.%d{yyyy-MM-dd}.%i.log.gz` gives `app.2026-12-01.0.log.gz`. The Files view lists these archives and reads them as complete, unchanging files. `.zip` archives, other compression formats and archives that hold several files are out of scope.

### Discovery and listing

- In a registered directory, `*.log.gz` files are listed with the `*.log` files, under the same rules: no hidden names or directory-entry links, the same 10,000-entry scan and 1000-file listing limits shared by both kinds. Other `.gz` files are not listed.
- A registered file is read as gzip when its name ends in `.gz`, whatever comes before; otherwise as text. The kind follows the name, so a listing never opens a file. A read checks the gzip header and reports a file that is not gzip (see below).
- `ListLogFiles` adds `compressed="true"` to the `log-file` of an archive (`"compressed": true` in JSON; absent for text files). `size` remains the size on disk. The listing does not read archives, so it gives no uncompressed size.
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

## Recent events

`LoggingBackends` isolates optional logback classes. `LogbackBackend` captures into a ring of 256 events by default, with INFO as its default threshold; threshold changes are operations. The global property `berlioz.admin.logs.recent-capacity` sets the size of the ring, from 1 to 4096 (out-of-range numbers are clamped, other values ignored, each reported once). `AdminFilter.init()` usually starts the capture before Berlioz loads its settings, so `LoggingBackends` applies the property from a Berlioz `ConfigListener`, on every load and reload, and at once if the settings are already loaded; it never reads a property before Berlioz is set up, which would load the settings early. A resize publishes the new ring before copying the most recent events into it, and a logging thread that finds the ring replaced after adding its event adds it again, so no event is lost and adding still does not lock; a slot only takes a more recent event than the one it holds. A reader may miss events while they are copied. `RecentEvent` copies bounded text (8192 characters), names (256), causes (8) and stack steps per throwable (16), avoiding retention of arbitrary logging event objects. Backend lifecycle cleanup must remove capture resources on undeploy.

The Recent view lists events most recent first; generator output stays in capture order. Refresh is manual: replacing the rows collapses any open stack trace, so the view does not poll.

## Implementation and tests

Java: `overlay/src/main/java/org/pageseeder/bzadmin/log/` (archives: `GzipReader`, `LogTail.readCompressed`); frontend: `frontend/src/js/pages/bzadmin-logs.js`; XSLT: `overlay/src/main/resources/META-INF/berlioz/xslt/html/bzadmin/logs.xsl`. Adapter tests run separately with logback; `NoLogbackHostTest` checks its absence. `AdminOperationsTest` covers bounded file operations. Log4j2 live capture remains future scope.
