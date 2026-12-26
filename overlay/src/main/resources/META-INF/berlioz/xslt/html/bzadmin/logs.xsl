<?xml version="1.0"?>
<!--
  Display the logs of the application, in four views: the recent events captured by the logging
  adapter ('logs-recent', the default), the log files ('logs-files', view=files), one of which
  is shown in #log-content ('logs-raw', also a page of its own in the Files view), the requests of
  a log file analysed as a request log ('logs-requests', a page of its own), the trends of a request
  log ('logs-trends', and 'logs-trend' for the page of one file, beta), and the logging configuration ('logs-config',
  view=config).
-->
<xsl:stylesheet version="2.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                              xmlns:f="http://pageseeder.org/berlioz/xslt/function"
                              xmlns:xs="http://www.w3.org/2001/XMLSchema"
                              exclude-result-prefixes="#all">

<!-- The views of the logs: the recent events, or the log files (also for a log file) -->
<xsl:template match="content[@name='logs-recent']|content[@name='logs-raw']|content[@name='logs-requests']|content[@name='logs-trend']|content[@name='logs-trends']" mode="bzadmin-secondary-nav">
  <xsl:variable name="view" select="f:logs-view(.)"/>
  <xsl:call-template name="bzadmin-secondary-link">
    <xsl:with-param name="href"   select="f:to-path('/bzadmin/logs')"/>
    <xsl:with-param name="label"  select="'Recent'"/>
    <xsl:with-param name="active" select="$view = ''"/>
  </xsl:call-template>
  <xsl:call-template name="bzadmin-secondary-link">
    <xsl:with-param name="href"   select="concat(f:to-path('/bzadmin/logs'), '?view=files')"/>
    <xsl:with-param name="label"  select="'Files'"/>
    <xsl:with-param name="active" select="$view = 'files'"/>
  </xsl:call-template>
  <xsl:call-template name="bzadmin-secondary-link">
    <xsl:with-param name="href"   select="f:to-path('/bzadmin/logs/requests')"/>
    <xsl:with-param name="label"  select="'Requests'"/>
    <xsl:with-param name="active" select="$view = 'requests'"/>
  </xsl:call-template>
  <xsl:call-template name="bzadmin-secondary-link">
    <xsl:with-param name="href"   select="f:to-path('/bzadmin/logs/trends')"/>
    <xsl:with-param name="label"  select="'Trends'"/>
    <xsl:with-param name="active" select="$view = 'trends'"/>
  </xsl:call-template>
  <xsl:call-template name="bzadmin-secondary-link">
    <xsl:with-param name="href"   select="concat(f:to-path('/bzadmin/logs'), '?view=config')"/>
    <xsl:with-param name="label"  select="'Configuration'"/>
    <xsl:with-param name="active" select="$view = 'config'"/>
  </xsl:call-template>
</xsl:template>

<!--
  The view of the logs page: 'files' (the log files, and a log file), 'requests' (a log file
  analysed as a request log), 'trends' (the trends of a request log), 'config' (the logging
  configuration), or '' for the recent events
-->
<xsl:function name="f:logs-view" as="xs:string">
  <xsl:param name="content" as="element(content)"/>
  <xsl:variable name="root" select="$content/root()/root"/>
  <xsl:variable name="view" select="string($root/header/http-parameters/parameter[@name = 'view'][1])"/>
  <xsl:sequence select="if ($root/@service = 'bzadmin-logs-raw' or $view = 'files') then 'files'
                        else if ($root/@service = 'bzadmin-logs-requests') then 'requests'
                        else if ($root/@service = ('bzadmin-logs-trends', 'bzadmin-logs-trends-file')) then 'trends'
                        else if ($view = 'config') then 'config' else ''"/>
</xsl:function>

<!--
  The logging configuration: the whole Configuration view, or a notice above the other views when
  logging does not write events or loses some
-->
<xsl:template match="content[@name='logs-config']" mode="bzadmin-content">
  <xsl:variable name="view" select="f:logs-view(.)"/>
  <xsl:for-each select="logging-configuration">
    <xsl:choose>
      <xsl:when test="$view = 'config'">
        <xsl:apply-templates select="." mode="bzadmin-logs-config"/>
      </xsl:when>
      <xsl:when test="@verdict = ('problems', 'not-writing')">
        <section>
          <div class="alert callout logging-notice" role="alert">
            <p><svg-icon name="warning"/> <b><xsl:value-of select="f:logging-verdict(@verdict)"/></b>
            <xsl:text> </xsl:text><a href="{f:to-path('/bzadmin/logs')}?view=config">See the logging configuration</a>.</p>
          </div>
        </section>
      </xsl:when>
    </xsl:choose>
  </xsl:for-each>
</xsl:template>

<!-- The sentence that states a verdict of the logging configuration -->
<xsl:function name="f:logging-verdict" as="xs:string">
  <xsl:param name="verdict" as="xs:string"/>
  <xsl:sequence select="if ($verdict = 'writing') then 'Logging writes events.'
                   else if ($verdict = 'problems') then 'Logging has problems: some events may be lost.'
                   else if ($verdict = 'not-writing') then 'Logging writes events nowhere: no appender writes.'
                   else if ($verdict = 'unsupported') then 'The logging configuration can only be inspected with logback.'
                   else 'The logging configuration cannot be inspected with this version of logback: it needs logback 1.5.'"/>
</xsl:function>

<!-- The description of an issue of the logging configuration -->
<xsl:function name="f:logging-issue" as="item()*">
  <xsl:param name="issue" as="element(issue)"/>
  <xsl:variable name="file" select="concat('[', $issue/@location, ']/', $issue/@path)"/>
  <xsl:choose>
    <xsl:when test="$issue/@type = 'stopped-appender'">The appender <code><xsl:value-of select="($issue/@name, $issue/@appender)[1]"/></code> is not started: logback drops its events.</xsl:when>
    <xsl:when test="$issue/@type = 'no-output'">The logger <code><xsl:value-of select="$issue/@logger"/></code> has no output: no appender that writes is attached to it or, while it is additive, to its ancestors.</xsl:when>
    <xsl:when test="$issue/@type = 'error-status'"><xsl:value-of select="$issue/@count"/> error status message<xsl:if test="$issue/@count != 1">s</xsl:if> since the last reset.</xsl:when>
    <xsl:when test="$issue/@type = 'warning-status'"><xsl:value-of select="$issue/@count"/> warning status message<xsl:if test="$issue/@count != 1">s</xsl:if> since the last reset.</xsl:when>
    <xsl:when test="$issue/@type = 'console-only'">Every appender that writes is a console appender: under a container, the console may go nowhere visible.</xsl:when>
    <xsl:when test="$issue/@type = 'statuses-dropped'">logback reported <xsl:value-of select="$issue/@count"/> status messages and keeps 300: some are not shown.</xsl:when>
    <xsl:when test="$issue/@type = 'startup-file-failed'">At startup, <code><xsl:value-of select="$file"/></code> failed to load, and Berlioz used a later file.</xsl:when>
    <xsl:when test="$issue/@type = 'startup-file-with-errors'">At startup, <code><xsl:value-of select="$file"/></code> loaded with <xsl:value-of select="$issue/@count"/> problem<xsl:if test="$issue/@count != 1">s</xsl:if>: see the status messages.</xsl:when>
    <xsl:when test="$issue/@type = 'startup-console-default'">At startup, no logging file could be loaded: Berlioz logs to the console at INFO.</xsl:when>
    <xsl:otherwise><xsl:value-of select="$issue/@type"/></xsl:otherwise>
  </xsl:choose>
</xsl:function>

<!--
  The Configuration view: the verdict and its issues, the appenders and loggers, the status messages,
  and what Berlioz did at startup
-->
<xsl:template match="logging-configuration" mode="bzadmin-logs-config">
  <xsl:variable name="config" select="."/>
  <section>
    <xsl:apply-templates select="." mode="bzadmin-logs-config-metrics"/>
  </section>
  <!-- The verdict: a tick when logging writes events, a callout with the issues otherwise -->
  <xsl:variable name="inspected" select="@verdict = ('writing', 'problems', 'not-writing')"/>
  <section class="panel logging-status" aria-labelledby="logging-status-title">
    <h2 id="logging-status-title">Status<xsl:if test="$inspected"><xsl:text> </xsl:text><button type="button" class="info-button link-button" popovertarget="logging-status-about" aria-label="About the status"><svg-icon name="info-circle"/></button></xsl:if></h2>
    <xsl:if test="$inspected">
    <div id="logging-status-about" class="info-popover" popover="">
      <p>The status of logback's logger context as it is now: its appenders, its loggers, its status messages since the last reset, and what Berlioz did at startup.</p>
      <p>"Writes" means that logback will try to write: it does not say that the output is read. An appender that fails on every write without stopping is reported as writing, with its error status messages.</p>
    </div>
    </xsl:if>
    <xsl:choose>
      <xsl:when test="@verdict = ('problems', 'not-writing')">
        <div class="alert callout">
          <p><svg-icon name="warning"/><xsl:text> </xsl:text><b><xsl:value-of select="f:logging-verdict(@verdict)"/></b></p>
          <xsl:apply-templates select="." mode="bzadmin-logs-config-issues"/>
        </div>
      </xsl:when>
      <xsl:when test="@verdict = 'writing'">
        <p class="logging-ok"><svg-icon name="ok"/><xsl:text> </xsl:text><xsl:value-of select="f:logging-verdict(@verdict)"/></p>
        <xsl:if test="issue">
        <div class="warning callout"><xsl:apply-templates select="." mode="bzadmin-logs-config-issues"><xsl:with-param name="severity" select="false()"/></xsl:apply-templates></div>
        </xsl:if>
      </xsl:when>
      <xsl:otherwise>
        <p class="muted"><svg-icon name="info-circle"/><xsl:text> </xsl:text><xsl:value-of select="f:logging-verdict(@verdict)"/></p>
      </xsl:otherwise>
    </xsl:choose>
  </section>

  <xsl:if test="appender">
  <section class="panel">
    <h2>Appenders</h2>
    <div class="table-scroll" tabindex="0" role="group" aria-label="Appenders"><table class="basic-table logging-appenders" aria-label="Appenders">
      <thead><tr><th>Name</th><th>Class</th><th>State</th><th>File</th><th>Retention</th><th>Loggers</th></tr></thead>
      <tbody>
        <xsl:for-each select="appender">
          <tr data-id="{@id}">
            <td><xsl:value-of select="@name"/><xsl:if test="@holder"><span class="muted"> in <xsl:value-of select="($config/appender[@id = current()/@holder]/@name, current()/@holder)[1]"/></span></xsl:if></td>
            <td title="{@class}"><xsl:sequence select="f:abbr-classname(@class)"/></td>
            <td>
              <xsl:choose>
                <xsl:when test="@capture = 'true'"><span class="tag">recent events</span></xsl:when>
                <xsl:when test="@started = 'false'"><span class="tag warning">not started</span></xsl:when>
                <xsl:when test="@writes = 'true'"><span class="tag success">writes</span></xsl:when>
                <xsl:otherwise><span class="tag">does not write</span></xsl:otherwise>
              </xsl:choose>
            </td>
            <td><xsl:if test="@file"><code><xsl:value-of select="@file"/></code></xsl:if></td>
            <td>
              <xsl:choose>
                <xsl:when test="@retention = 'never-rolled'">Never rolled</xsl:when>
                <xsl:when test="@retention = 'never-deleted'">Archives never deleted</xsl:when>
                <xsl:when test="@retention = 'time-limited'"><xsl:value-of select="f:count(@max-history)"/> period<xsl:if test="@max-history != '1'">s</xsl:if></xsl:when>
                <xsl:when test="@retention = 'size-limited'">Limited by size</xsl:when>
                <xsl:when test="@retention = 'unknown'">Unknown</xsl:when>
              </xsl:choose>
            </td>
            <td><xsl:value-of select="tokenize(@loggers, ' ')" separator=", "/></td>
          </tr>
        </xsl:for-each>
      </tbody>
    </table></div>
  </section>
  </xsl:if>

  <xsl:for-each select="loggers[logger]">
  <section class="panel">
    <h2>Loggers</h2>
    <p class="muted">The root and the loggers with a level or appenders of their own<xsl:if test="number(@total) gt count(logger)">: the first <xsl:value-of select="f:count(count(logger))"/> of <xsl:value-of select="f:count(@total)"/></xsl:if>.</p>
    <div class="table-scroll" tabindex="0" role="group" aria-label="Loggers"><table class="basic-table logging-loggers" aria-label="Loggers">
      <thead><tr><th>Name</th><th>Level</th><th>Effective level</th><th>Additive</th><th>Appenders</th><th>Output</th></tr></thead>
      <tbody>
        <xsl:for-each select="logger">
          <tr>
            <td><code><xsl:value-of select="@name"/></code></td>
            <td><xsl:value-of select="@level"/></td>
            <td><xsl:value-of select="@effective-level"/></td>
            <td><xsl:value-of select="if (@additive = 'true') then 'Yes' else 'No'"/></td>
            <td><xsl:value-of select="for $id in tokenize(@appenders, ' ') return string(($config/appender[@id = $id]/@name, $id)[1])" separator=", "/></td>
            <td><xsl:choose>
              <xsl:when test="@output = 'true'"><span class="tag success">yes</span></xsl:when>
              <xsl:when test="@effective-level = 'OFF'"><span class="tag">off</span></xsl:when>
              <xsl:otherwise><span class="tag warning">none</span></xsl:otherwise>
            </xsl:choose></td>
          </tr>
        </xsl:for-each>
      </tbody>
    </table></div>
    <xsl:if test="../turbo-filter">
    <p>Turbo filters, which can accept or deny events whatever the levels: <xsl:for-each select="../turbo-filter"><code title="{@class}"><xsl:sequence select="f:abbr-classname(@class)"/></code><xsl:if test="position() != last()">, </xsl:if></xsl:for-each>.</p>
    </xsl:if>
  </section>
  </xsl:for-each>

  <xsl:for-each select="statuses">
  <section class="panel">
    <h2>Status messages</h2>
    <p class="muted">The warnings and errors that logback reported <xsl:value-of select="if (@since = 'reset') then 'since its last reset' else 'since it started'"/>, most recent first:
      <xsl:value-of select="f:count(@errors)"/> error<xsl:if test="@errors != 1">s</xsl:if>, <xsl:value-of select="f:count(@warnings)"/> warning<xsl:if test="@warnings != 1">s</xsl:if>, <xsl:value-of select="f:count(@infos)"/> information message<xsl:if test="@infos != 1">s</xsl:if>.</p>
    <xsl:if test="status">
    <div class="table-scroll" tabindex="0" role="group" aria-label="Status messages"><table class="basic-table events logging-statuses" aria-label="Status messages">
      <thead><tr><th class="time">Time</th><th class="level">Level</th><th>Origin</th><th>Message</th></tr></thead>
      <tbody>
        <xsl:for-each select="status">
          <tr class="{lower-case(@level)}">
            <td><xsl:sequence select="f:last-modified(@time)"/></td>
            <td><svg-icon name="{if (@level = 'ERROR') then 'error' else 'warning'}" title="{@level}"/></td>
            <td title="{@origin}"><xsl:if test="@origin"><xsl:sequence select="f:abbr-classname(@origin)"/></xsl:if></td>
            <td><xsl:value-of select="@message"/>
              <xsl:for-each select="cause"><br/><span class="muted">Caused by: <xsl:value-of select="@class"/><xsl:if test="@message">: <xsl:value-of select="@message"/></xsl:if></span></xsl:for-each>
            </td>
          </tr>
        </xsl:for-each>
      </tbody>
    </table></div>
    </xsl:if>
  </section>
  </xsl:for-each>

  <xsl:apply-templates select="startup" mode="bzadmin-logs-config"/>

  <xsl:if test="resets or scan">
  <section class="panel">
    <h2>Resets and scan</h2>
    <xsl:for-each select="resets">
    <p><xsl:choose>
      <xsl:when test="@count = 0">No reset of the logger context observed since bzadmin started.</xsl:when>
      <xsl:otherwise><xsl:value-of select="f:count(@count)"/> reset<xsl:if test="@count != 1">s</xsl:if> of the logger context observed, the last <xsl:sequence select="f:last-modified(@last)"/>. Berlioz resets it once for each logback file it tries; a <code>scan</code> reconfiguration resets it too.</xsl:otherwise>
    </xsl:choose></p>
    </xsl:for-each>
    <xsl:for-each select="scan">
    <p><xsl:choose>
      <xsl:when test="@enabled = 'true'">logback watches <xsl:value-of select="tokenize(@files, ' ')" separator=", "/> for changes (<code>scan</code>).</xsl:when>
      <xsl:otherwise>logback does not watch its configuration for changes.</xsl:otherwise>
    </xsl:choose></p>
    </xsl:for-each>
  </section>
  </xsl:if>
</xsl:template>

<!--
  The issues of the logging configuration, with their severity unless the callout already states it
  (the warning callout only lists warnings)
-->
<xsl:template match="logging-configuration" mode="bzadmin-logs-config-issues">
  <xsl:param name="severity" select="true()" as="xs:boolean"/>
  <xsl:if test="issue">
  <ul class="logging-issues">
    <xsl:for-each select="issue">
      <li class="{@severity}"><xsl:if test="$severity"><span class="tag{if (@severity = 'error') then ' warning' else ''}"><xsl:value-of select="@severity"/></span><xsl:text> </xsl:text></xsl:if><xsl:sequence select="f:logging-issue(.)"/></li>
    </xsl:for-each>
  </ul>
  </xsl:if>
</xsl:template>

<!--
  The key metrics of the Configuration view:the logging implementation and the file that configured
  it, the appenders that write, the level of the root logger and the status messages of logback.
  Without logback, only the implementation is available.
-->
<xsl:template match="logging-configuration" mode="bzadmin-logs-config-metrics">
  <xsl:variable name="appenders" select="appender[not(@capture = 'true')]"/>
  <xsl:variable name="stopped" select="count($appenders[@started = 'false'])"/>
  <xsl:variable name="root" select="loggers/logger[@name = 'ROOT']"/>
  <xsl:variable name="in-use" select="startup/candidate[@in-use = 'true']"/>
  <xsl:variable name="others" select="if (loggers) then xs:integer(loggers/@total) - count($root) else 0"/>
  <dl class="key-metrics" id="logging-metrics">
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Implementation'"/>
      <xsl:with-param name="value" select="if (@version) then concat(@framework, ' ', @version) else tokenize(@framework, '\.')[last()]"/>
      <xsl:with-param name="zero-muted" select="false()"/>
      <xsl:with-param name="detail" select="if ($in-use) then concat('[', $in-use/@location, ']/', $in-use/@path)
        else if (startup/@initialised = 'false') then 'Not configured by Berlioz'
        else if (startup/@configuration = 'console-default') then 'Console at INFO: no file loaded'
        else if (startup) then 'Its own configuration' else ()"/>
    </xsl:call-template>
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Appenders writing'"/>
      <xsl:with-param name="value" select="if (@verdict = 'unsupported') then () else f:count(count($appenders[@writes = 'true']))"/>
      <xsl:with-param name="detail" select="if (@verdict = 'unsupported') then () else concat('Of ', f:count(count($appenders)), if ($stopped gt 0) then concat(', ', $stopped, ' not started') else '')"/>
      <xsl:with-param name="warning" select="$stopped gt 0 or @verdict = 'not-writing'"/>
    </xsl:call-template>
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Root level'"/>
      <xsl:with-param name="value" select="string($root/@effective-level)"/>
      <xsl:with-param name="detail" select="if (not($root)) then ()
        else if ($others = 0) then 'No other logger configured'
        else concat(f:count($others), if ($others = 1) then ' other logger configured' else ' other loggers configured')"/>
    </xsl:call-template>
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Status errors'"/>
      <xsl:with-param name="value" select="if (statuses) then f:count(statuses/@errors) else ()"/>
      <xsl:with-param name="detail" select="if (statuses) then concat(f:count(statuses/@warnings), if (statuses/@warnings = 1) then ' warning' else ' warnings', if (statuses/@since = 'reset') then ', since the last reset' else ', since logback started') else ()"/>
      <xsl:with-param name="warning" select="number(statuses/@errors) gt 0"/>
    </xsl:call-template>
  </dl>
</xsl:template>

<!--
  What Berlioz did at startup, from its snapshot
-->
<xsl:template match="startup" mode="bzadmin-logs-config">
  <section class="panel logging-startup">
    <h2>Startup</h2>
    <xsl:choose>
      <xsl:when test="@initialised = 'false'">
        <p>Berlioz did not configure logging: it was not started by its <code>AppInitializer</code>.</p>
      </xsl:when>
      <xsl:otherwise>
        <p class="muted">What Berlioz did when the application started<xsl:if test="@time">, <xsl:sequence select="f:last-modified(@time)"/></xsl:if><xsl:if test="@mode"> (mode <code><xsl:value-of select="@mode"/></code>)</xsl:if>.</p>
        <xsl:if test="@current = 'false'">
        <div class="warning callout"><p>Logging was reconfigured after startup, so this record may no longer apply.</p></div>
        </xsl:if>
        <p><xsl:choose>
          <xsl:when test="@configuration = 'file'">Berlioz configured <xsl:value-of select="@framework"/> with <code>[<xsl:value-of select="candidate[@in-use = 'true']/@location"/>]/<xsl:value-of select="candidate[@in-use = 'true']/@path"/></code>.</xsl:when>
          <xsl:when test="@configuration = 'console-default'">No logging file could be loaded: Berlioz logs to the console at INFO.</xsl:when>
          <xsl:when test="@configuration = 'native'">Berlioz looked at none of its logging files (<code>berlioz.logging=native</code>): the backend uses its own configuration.</xsl:when>
          <xsl:otherwise>Berlioz found none of its logging files: logback uses its own configuration, perhaps a <code>logback.xml</code> on the classpath.</xsl:otherwise>
        </xsl:choose>
        <xsl:if test="@backend and @backend != 'logback'"> SLF4J uses <code><xsl:value-of select="@backend"/></code><xsl:if test="@logger-factory"> (<code><xsl:value-of select="@logger-factory"/></code>)</xsl:if>.</xsl:if></p>
        <xsl:for-each select="native-setting">
        <p>The system property <code><xsl:value-of select="@name"/></code> is set to <code><xsl:value-of select="@value"/></code>, a hint that Berlioz does not check.</p>
        </xsl:for-each>
        <xsl:if test="candidate">
        <div class="table-scroll" tabindex="0" role="group" aria-label="Logging files considered"><table class="basic-table logging-candidates" aria-label="Logging files considered">
          <thead><tr><th>File</th><th>Framework</th><th>Outcome</th><th>Problems</th></tr></thead>
          <tbody>
            <xsl:for-each select="candidate">
              <tr>
                <td><code>[<xsl:value-of select="@location"/>]/<xsl:value-of select="@path"/></code><xsl:if test="@in-use = 'true'"><xsl:text> </xsl:text><span class="tag success">in use</span></xsl:if></td>
                <td><xsl:value-of select="@framework"/></td>
                <td><span class="tag{if (@outcome = ('failed', 'loaded-with-errors')) then ' warning' else if (@outcome = 'loaded') then ' success' else ''}"><xsl:value-of select="@outcome"/></span>
                  <xsl:if test="@framework = 'log4j' and @in-use = 'true'"><xsl:text> </xsl:text><span class="tag">deprecated</span></xsl:if></td>
                <td>
                  <xsl:if test="@failure"><p><xsl:value-of select="@failure"/></p></xsl:if>
                  <xsl:for-each select="problem"><p><span class="muted"><xsl:value-of select="upper-case(@level)"/></span><xsl:text> </xsl:text><xsl:value-of select="@message"/></p></xsl:for-each>
                  <xsl:if test="@problem-count and not(problem)"><xsl:value-of select="f:count(@problem-count)"/>: the details are in the startup log.</xsl:if>
                </td>
              </tr>
            </xsl:for-each>
          </tbody>
        </table></div>
        </xsl:if>
      </xsl:otherwise>
    </xsl:choose>
  </section>
</xsl:template>

<!--
  Displays the log files that can be read (Files view), with a form to show one in #log-content
-->
<xsl:template match="content[@name='logs-files']" mode="bzadmin-content">
<xsl:if test="f:logs-view(.) = 'files'">
<section>
  <xsl:apply-templates select="log-files[descendant::log-file]" mode="bzadmin-logs-key-metrics"/>
</section>
<section class="panel">
  <p class="muted">
    <xsl:choose>
      <xsl:when test="log-files/@origin = 'configured'">The directories and files listed in the global property <code>berlioz.admin.logs</code>.</xsl:when>
      <xsl:when test="log-files/@origin = 'detected'">The directories of the file appenders of the logging framework. To list others, set the global property <code>berlioz.admin.logs</code>.</xsl:when>
    </xsl:choose>
  </p>
  <xsl:if test="descendant::log-file">
  <form id="switch-logs" action="{f:to-path('/bzadmin/logs/raw')}">
    <label for="switch-logs-file">Select a log file to view:</label>
    <div class="input-group">
      <select id="switch-logs-file" class="input-group-field" name="id">
        <xsl:apply-templates select="log-files" mode="bzadmin-logs-options"/>
      </select>
      <div class="input-group-button">
        <button type="submit" class="button">Show<span class="visually-hidden"> log file</span></button>
      </div>
    </div>
  </form>
  </xsl:if>
  <xsl:if test="not(descendant::log-file)">
  <p>
    <xsl:choose>
      <xsl:when test="log-files/@origin = 'configured'">No log files in the directories and files of <code>berlioz.admin.logs</code>.</xsl:when>
      <xsl:otherwise>No log files: list their directories or files in the global property <code>berlioz.admin.logs</code>.</xsl:otherwise>
    </xsl:choose>
  </p>
  </xsl:if>
  <xsl:for-each select="descendant::log-directory[@truncated = 'true']">
  <p>Only the <xsl:value-of select="f:count(count(log-file))"/> most recent of the <xsl:value-of select="f:count(@total)"/> log files of <i><xsl:value-of select="@name"/></i> are listed: open the others by name, <code><xsl:value-of select="f:to-path('/bzadmin/logs/raw')"/>?name=<xsl:value-of select="@name"/>/…</code>.</p>
  </xsl:for-each>
</section>
<xsl:if test="descendant::log-file">
<xsl:apply-templates select="log-files" mode="bzadmin-logs-days"/>
<section id="log-content" class="panel">
  <div class="table-scroll" tabindex="0" role="group" aria-label="Log files"><sortable-table>
  <table class="basic-table log-files-table" aria-label="Log files">
    <thead>
      <tr>
        <th>Name</th>
        <th>Directory</th>
        <th class="size number">Size</th>
        <th class="modified">Last modified</th>
      </tr>
    </thead>
    <tbody>
      <xsl:for-each select="descendant::log-file">
        <xsl:sort select="@datetime" order="descending"/>
        <tr>
          <td><div class="log-file-name"><a href="{f:to-path('/bzadmin/logs/raw')}?id={@id}" class="log-file-link" data-id="{@id}"><xsl:value-of select="@name"/></a>
            <xsl:if test="f:request-log-name(@name)"><xsl:text> </xsl:text><a href="{f:to-path('/bzadmin/logs/requests')}?id={@id}" class="button small hollow request-log-link">Analyse requests</a></xsl:if></div></td>
          <td title="{parent::log-directory/@path}"><xsl:value-of select="parent::log-directory/@name"/></td>
          <td data-sort="{@size}"><xsl:value-of select="f:to-size(@size)"/><xsl:if test="@compressed = 'true'"> (compressed)</xsl:if></td>
          <td data-sort="{@datetime}"><xsl:sequence select="f:last-modified(@datetime)"/></td>
        </tr>
      </xsl:for-each>
    </tbody>
  </table>
  </sortable-table></div>
</section>
</xsl:if>
</xsl:if>
</xsl:template>

<!--
  The options to select a log file, grouped by the period of the date in their names (see f:log-period):
  undated files first under 'Current', so that the live log is selected by default, then the periods
  and the files in them from newest to oldest, then the undated archives, which are not current.
  Without dated files or undated archives, the options are not grouped.
-->
<xsl:template match="log-files" mode="bzadmin-logs-options">
  <!-- The ID of the file to select, if any -->
  <xsl:param name="selected" select="''" as="xs:string"/>
  <!-- Whether to list only the files named as request logs, and the file selected -->
  <xsl:param name="requests-only" select="false()" as="xs:boolean"/>
  <xsl:variable name="files" select="descendant::log-file[not($requests-only) or f:request-log-name(@name) or @id = $selected]"/>
  <!-- The directory is shown when the files come from more than one place -->
  <xsl:variable name="prefixed" select="count(log-directory) + (if (log-file) then 1 else 0) gt 1"/>
  <xsl:variable name="grouped" select="some $file in $files satisfies f:log-group($file) != ''"/>
  <xsl:for-each-group select="$files" group-by="f:log-group(.)">
    <xsl:sort select="if (current-grouping-key() = '') then 2 else if (current-grouping-key() = '#archives') then 0 else 1" data-type="number" order="descending"/>
    <xsl:sort select="current-grouping-key()" order="descending"/>
    <xsl:variable name="options" as="element(option)*">
      <xsl:for-each select="current-group()">
        <xsl:sort select="f:log-date(@name)" order="descending"/>
        <xsl:sort select="@name"/>
        <xsl:sort select="string(parent::log-directory/@name)"/>
        <option value="{@id}"><xsl:if test="@id = $selected"><xsl:attribute name="selected">selected</xsl:attribute></xsl:if><xsl:value-of select="if ($prefixed and parent::log-directory) then concat(parent::log-directory/@name, '/', @name) else @name"/> (<xsl:value-of select="f:to-size(@size)"/><xsl:if test="@compressed = 'true'">, compressed</xsl:if>)</option>
      </xsl:for-each>
    </xsl:variable>
    <xsl:choose>
      <xsl:when test="$grouped"><optgroup label="{if (current-grouping-key() = '') then 'Current' else if (current-grouping-key() = '#archives') then 'Undated archives' else current-grouping-key()}"><xsl:sequence select="$options"/></optgroup></xsl:when>
      <xsl:otherwise><xsl:sequence select="$options"/></xsl:otherwise>
    </xsl:choose>
  </xsl:for-each-group>
</xsl:template>

<!--
  The date in the name of a log file: 'yyyy-mm-dd' for a daily file, 'yyyy-mm' for a monthly file, or
  '' when undated. The parts are separated by '-' or '_', the year is 19xx or 20xx, the month 01-12 and
  the day 01-31, with no digit adjoining the date, so that 'build-202611.log' is not dated. The name is
  used rather than the time last modified, which changes when files are copied or restored.
-->
<xsl:function name="f:log-date" as="xs:string">
  <xsl:param name="name" as="xs:string"/>
  <xsl:variable name="dates" as="xs:string*">
    <xsl:analyze-string select="$name" regex="(^|[^0-9])((19|20)[0-9]{{2}})[-_](0[1-9]|1[0-2])([-_](0[1-9]|[12][0-9]|3[01]))?([^0-9]|$)">
      <xsl:matching-substring>
        <xsl:sequence select="string-join((regex-group(2), regex-group(4), regex-group(6)[. != '']), '-')"/>
      </xsl:matching-substring>
    </xsl:analyze-string>
  </xsl:variable>
  <xsl:sequence select="string($dates[1])"/>
</xsl:function>

<!--
  The period that groups a log file in the selector: the month of a daily file ('yyyy-mm'), the year of
  a monthly file ('yyyy'), otherwise every group would hold one file, or '' when undated.
-->
<xsl:function name="f:log-period" as="xs:string">
  <xsl:param name="name" as="xs:string"/>
  <xsl:variable name="date" select="f:log-date($name)"/>
  <xsl:sequence select="if (string-length($date) = 10) then substring($date, 1, 7)
                        else if (string-length($date) = 7) then substring($date, 1, 4) else ''"/>
</xsl:function>

<!--
  The group of a log file in the selector: the period of the date in its name (see f:log-period), or
  '#archives' for an undated archive, which is not a current file, or '' for another undated file.
-->
<xsl:function name="f:log-group" as="xs:string">
  <xsl:param name="file" as="element(log-file)"/>
  <xsl:variable name="period" select="f:log-period($file/@name)"/>
  <xsl:sequence select="if ($period = '' and $file/@compressed = 'true') then '#archives' else $period"/>
</xsl:function>

<!--
  The day of a log file: the date in its name when it is a valid daily date ('yyyy-mm-dd'), or ''
-->
<xsl:function name="f:log-day" as="xs:string">
  <xsl:param name="name" as="xs:string"/>
  <xsl:variable name="date" select="f:log-date($name)"/>
  <xsl:sequence select="if (string-length($date) = 10 and $date castable as xs:date) then $date else ''"/>
</xsl:function>

<!-- The log files by the day in their names (see f:log-day), for the size by day -->
<xsl:key name="log-day" match="log-file" use="f:log-day(@name)"/>

<!--
  The size of the listed files by the date in their names, so that patterns and unusual days stand
  out: one bar per day over the last 30 days, to the date on the server (@today; the latest day with a
  file if it is later, or if @today is missing), a day without a file an empty slot. An archive counts
  at the uncompressed size its gzip trailer reports (@reported-size), or else at its size on disk, and
  the days that include such archives are marked. The essentials under the bars describe them (see
  bzadmin-logs-days-description); the list of files under it has the details. Files without a daily date and files dated before the
  range are summarized. Shown when a file has a daily date. A panel of its own above #log-content,
  removed by the script when a file is shown there. Sizes are those of the files now, not the amount
  logged on a day: the popover of the heading says so.
-->
<xsl:template match="log-files" mode="bzadmin-logs-days">
  <xsl:variable name="files" select="descendant::log-file"/>
  <xsl:variable name="daily" select="$files[f:log-day(@name) != '']"/>
  <xsl:variable name="dates" select="distinct-values($daily/xs:date(f:log-day(@name)))" as="xs:date*"/>
  <xsl:if test="exists($dates)">
    <xsl:variable name="root" select="."/>
    <xsl:variable name="today" select="if (@today castable as xs:date) then xs:date(@today) else ()" as="xs:date?"/>
    <xsl:variable name="last" select="max(($today, $dates))" as="xs:date"/>
    <xsl:variable name="first" select="$last - xs:dayTimeDuration('P29D')" as="xs:date"/>
    <xsl:variable name="range" select="for $i in 0 to 29 return $first + xs:dayTimeDuration(concat('P', $i, 'D'))" as="xs:date*"/>
    <xsl:variable name="earlier" select="$daily[xs:date(f:log-day(@name)) lt $first]"/>
    <xsl:variable name="days" as="element(day)*">
      <xsl:for-each select="$range">
        <xsl:variable name="day" select="key('log-day', string(.), $root)"/>
        <day date="{.}" files="{count($day)}" size="{sum($day/f:log-size(.))}"
             on-disk="{exists($day[@compressed = 'true'][not(@reported-size castable as xs:integer)])}"/>
      </xsl:for-each>
    </xsl:variable>
    <section id="log-days" class="panel log-days" aria-labelledby="log-days-title">
      <h2 id="log-days-title">Size of files by date in their name <button type="button" class="info-button link-button" popovertarget="log-days-about" aria-label="About the size by date"><svg-icon name="info-circle"/></button></h2>
      <div id="log-days-about" class="info-popover" popover="">
        <p>The size of the files with each date in their name over the last 30 days, to today on the server, as the files are now: not the amount logged on that day. Rolling by size can split a day across files, and a file can be copied, truncated or removed after the day it names.</p>
        <p>An archive counts at the uncompressed size that its gzip trailer reports, so that it compares with text files. When it cannot be read, as for an archive last modified more than a month ago, the archive counts at its size on disk and its day is marked.</p>
      </div>
      <bar-chart role="img" aria-label="Size of log files by date in their name, last 30 days" aria-describedby="log-days-description"
                 values="{string-join(for $d in $days return if ($d/@files = '0') then '' else string($d/@size), ',')}"
                 labels="{string-join($days/@date, ',')}"
                 counts="{string-join($days/@files, ',')}"
                 marked="{string-join($days[@on-disk = 'true']/@date, ',')}"
                 marked-label="Includes archives at their size on disk"/>
      <xsl:call-template name="bzadmin-logs-days-description">
        <xsl:with-param name="days" select="$days"/>
      </xsl:call-template>
      <xsl:apply-templates select="." mode="bzadmin-logs-days-summary">
        <xsl:with-param name="first" select="$first"/>
        <xsl:with-param name="earlier" select="$earlier"/>
      </xsl:apply-templates>
      <xsl:if test="log-directory[@truncated = 'true']">
        <p>Not all log files are listed, so only the days of the files listed are shown.</p>
      </xsl:if>
    </section>
  </xsl:if>
</xsl:template>

<!-- The size of a log file in the size by date: the uncompressed size of an archive when reported -->
<xsl:function name="f:log-size" as="xs:integer">
  <xsl:param name="file" as="element(log-file)"/>
  <xsl:sequence select="if ($file/@reported-size castable as xs:integer) then xs:integer($file/@reported-size)
                        else if ($file/@size castable as xs:integer) then xs:integer($file/@size) else 0"/>
</xsl:function>

<!--
  The essentials of the size by date, under the bars, and the description of the chart: the range, the
  average size of the days with files, the largest day and the days without a file, as runs (at most
  four, then how many other days).
-->
<xsl:template name="bzadmin-logs-days-description">
  <xsl:param name="days" as="element(day)*"/>
  <xsl:variable name="with" select="$days[@files != '0']"/>
  <xsl:variable name="largest" select="($with[xs:integer(@size) = max($with/xs:integer(@size))])[last()]"/>
  <!-- The runs of days without a file: the position of each start, and of the next day with a file -->
  <xsl:variable name="filled" select="for $i in 1 to count($days) return if ($days[$i]/@files != '0') then $i else ()" as="xs:integer*"/>
  <xsl:variable name="starts" select="for $i in 1 to count($days) return
                                      if ($days[$i]/@files = '0' and ($i = 1 or $days[$i - 1]/@files != '0')) then $i else ()" as="xs:integer*"/>
  <xsl:variable name="runs" as="xs:string*">
    <xsl:for-each select="subsequence($starts, 1, 4)">
      <xsl:variable name="start" select="."/>
      <xsl:variable name="end" select="(min($filled[. gt $start]), count($days) + 1)[1] - 1"/>
      <xsl:sequence select="if ($end = $start) then string($days[$start]/@date) else concat($days[$start]/@date, ' to ', $days[$end]/@date)"/>
    </xsl:for-each>
  </xsl:variable>
  <xsl:variable name="listed" select="sum(for $s in subsequence($starts, 1, 4) return (min($filled[. gt $s]), count($days) + 1)[1] - $s)"/>
  <xsl:variable name="others" select="count($days) - count($with) - $listed"/>
  <dl id="log-days-description" class="log-days-description">
    <div><dt>Range</dt><dd><xsl:value-of select="concat($days[1]/@date, ' to ', $days[last()]/@date)"/></dd></div>
    <xsl:if test="exists($with)">
      <div><dt>Average</dt><dd><xsl:value-of select="concat(f:size(round(sum($with/xs:integer(@size)) div count($with))), ' a day')"/></dd></div>
      <div><dt>Largest</dt><dd><xsl:value-of select="concat(f:size($largest/@size), ' on ', $largest/@date)"/></dd></div>
    </xsl:if>
    <div><dt>No file</dt><dd><xsl:value-of select="if (empty($runs)) then 'None'
      else string-join(($runs, if ($others gt 0) then concat('and ', f:count($others), if ($others = 1) then ' other day' else ' other days') else ()), ', ')"/></dd></div>
  </dl>
</xsl:template>

<!--
  The files that are not in the bars: those without a daily date (current, monthly, undated archives,
  other dates) and those dated before the range shown.
-->
<xsl:template match="log-files" mode="bzadmin-logs-days-summary">
  <xsl:param name="first" as="xs:date"/>
  <xsl:param name="earlier" as="element(log-file)*"/>
  <xsl:variable name="undated" select="descendant::log-file[f:log-day(@name) = '']"/>
  <xsl:variable name="current" select="$undated[f:log-date(@name) = '' and not(@compressed = 'true')]"/>
  <xsl:variable name="archives" select="$undated[f:log-date(@name) = '' and @compressed = 'true']"/>
  <xsl:variable name="monthly" select="$undated[string-length(f:log-date(@name)) = 7]"/>
  <xsl:variable name="other" select="$undated[string-length(f:log-date(@name)) = 10]"/>
  <xsl:variable name="parts" as="xs:string*">
    <xsl:if test="$current">
      <xsl:variable name="names" as="xs:string*">
        <xsl:perform-sort select="distinct-values($current/@name)"><xsl:sort select="."/></xsl:perform-sort>
      </xsl:variable>
      <xsl:sequence select="concat(f:files(count($current), 'current file', 'current files'), ', ',
                                   string-join(subsequence($names, 1, 5), ', '),
                                   if (count($names) gt 5) then concat(' and ', f:count(count($names) - 5), ' others') else '',
                                   ' (', f:size(sum($current/@size)), ')')"/>
    </xsl:if>
    <xsl:if test="$monthly">
      <xsl:sequence select="concat(f:files(count($monthly), 'monthly file', 'monthly files'), ' (', f:size(sum($monthly/@size)), ')')"/>
    </xsl:if>
    <xsl:if test="$archives">
      <xsl:sequence select="concat(f:files(count($archives), 'undated archive', 'undated archives'), ' (', f:size(sum($archives/@size)), ' on disk)')"/>
    </xsl:if>
    <xsl:if test="$other">
      <xsl:sequence select="concat(f:files(count($other), 'file with another date', 'files with other dates'), ' (', f:size(sum($other/@size)), ')')"/>
    </xsl:if>
  </xsl:variable>
  <xsl:if test="exists($parts) or exists($earlier)">
    <ul class="log-days-summary">
      <xsl:if test="exists($parts)">
        <li>Without a day in their name: <xsl:value-of select="string-join($parts, '; ')"/>.</li>
      </xsl:if>
      <xsl:if test="exists($earlier)">
        <li><xsl:value-of select="f:files(count($earlier), 'file', 'files')"/> dated before <xsl:value-of select="$first"/>, from <xsl:value-of select="min($earlier/xs:date(f:log-day(@name)))"/>: <xsl:value-of select="f:size(sum($earlier/@size))"/>.</li>
      </xsl:if>
    </ul>
  </xsl:if>
</xsl:template>

<!-- A number of files: '1 current file', '1,234 current files' -->
<xsl:function name="f:files" as="xs:string">
  <xsl:param name="count" as="xs:integer"/>
  <xsl:param name="one" as="xs:string"/>
  <xsl:param name="many" as="xs:string"/>
  <xsl:sequence select="concat(f:count($count), ' ', if ($count = 1) then $one else $many)"/>
</xsl:function>

<!--
  The log files listed, their total size, the largest and the last modified
-->
<xsl:template match="log-files" mode="bzadmin-logs-key-metrics">
  <xsl:variable name="files" select="descendant::log-file"/>
  <xsl:variable name="largest" select="($files[number(@size) = max($files/@size/number())])[1]"/>
  <xsl:variable name="by-date" as="element(log-file)*">
    <xsl:perform-sort select="$files"><xsl:sort select="@datetime" order="descending"/></xsl:perform-sort>
  </xsl:variable>
  <xsl:variable name="latest" select="$by-date[1]"/>
  <xsl:variable name="directories" select="count(log-directory)"/>
  <dl class="key-metrics">
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Log files'"/>
      <xsl:with-param name="value" select="f:count(count($files))"/>
      <xsl:with-param name="detail" select="concat(if ($directories gt 0) then concat('In ', f:count($directories), if ($directories = 1) then ' directory' else ' directories') else 'Registered files',
                                                   if (log-directory[@truncated = 'true']) then ', not all listed' else '')"/>
    </xsl:call-template>
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Total size'"/>
      <xsl:with-param name="value" select="f:size(sum($files/@size))"/>
      <xsl:with-param name="detail" select="if ($files[@compressed = 'true']) then 'Of the files listed, on disk' else 'Of the files listed'"/>
    </xsl:call-template>
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Largest'"/>
      <xsl:with-param name="value" select="f:size($largest/@size)"/>
      <xsl:with-param name="detail" select="string($largest/@name)"/>
    </xsl:call-template>
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Last modified'"/>
      <xsl:with-param name="value" select="normalize-space(string(f:last-modified(xs:dateTime($latest/@datetime))))"/>
      <xsl:with-param name="detail" select="string($latest/@name)"/>
    </xsl:call-template>
  </dl>
</xsl:template>

<!--
  The errors and warnings among the events kept, the last error and the events captured; a level
  below the capture threshold is not available, since its events are not captured. Replaced with
  the events when they are refreshed (#recent-metrics). The number captured is not available when the
  events come from another generator, such as Bastille's GetRecentLogsEvents declared by the host.

  @param levels The levels, from the lowest
-->
<xsl:template match="recent-logs" mode="bzadmin-recent-key-metrics">
  <xsl:param name="levels" as="xs:string*"/>
  <xsl:variable name="threshold" select="index-of($levels, string(@threshold))"/>
  <xsl:variable name="errors-captured" select="not($threshold gt index-of($levels, 'ERROR'))"/>
  <xsl:variable name="warnings-captured" select="not($threshold gt index-of($levels, 'WARN'))"/>
  <xsl:variable name="errors" select="event[@level = 'ERROR']"/>
  <xsl:variable name="last-error" select="($errors[number(@timestamp) = max($errors/@timestamp/number())])[1]"/>
  <xsl:variable name="kept" select="concat('In the last ', f:count(count(event)), ' events')"/>
  <xsl:variable name="not-captured" select="concat('Not captured: the threshold is ', @threshold)"/>
  <dl class="key-metrics" id="recent-metrics">
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Errors'"/>
      <xsl:with-param name="value" select="if ($errors-captured) then f:count(count($errors)) else ()"/>
      <xsl:with-param name="detail" select="if ($errors-captured) then $kept else $not-captured"/>
      <xsl:with-param name="warning" select="exists($errors)"/>
    </xsl:call-template>
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Warnings'"/>
      <xsl:with-param name="value" select="if ($warnings-captured) then f:count(count(event[@level = 'WARN'])) else ()"/>
      <xsl:with-param name="detail" select="if ($warnings-captured) then $kept else $not-captured"/>
    </xsl:call-template>
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Last error'"/>
      <xsl:with-param name="value" select="if ($last-error) then normalize-space(string(f:datetime-diff(xs:dateTime($last-error/@datetime))))
                                           else if ($errors-captured) then 'None' else ()"/>
      <xsl:with-param name="detail" select="if ($last-error/@logger) then tokenize($last-error/@logger, '\.')[last()] else ()"/>
    </xsl:call-template>
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Captured'"/>
      <xsl:with-param name="value" select="if (@captured castable as xs:integer) then f:count(@captured) else ()"/>
      <xsl:with-param name="detail" select="if (@capacity castable as xs:integer) then concat('Since startup; last ', f:count(@capacity), ' kept') else 'Since startup'"/>
      <xsl:with-param name="info" as="node()*">
        <button type="button" class="info-button link-button" popovertarget="recent-info-capacity" aria-label="About the events kept"><svg-icon name="info-circle"/></button>
      </xsl:with-param>
    </xsl:call-template>
  </dl>
</xsl:template>

<!--
  Displays the recent events captured by the logging adapter (logback), or why there are none (Recent view)
-->
<xsl:template match="content[@name='logs-recent']" mode="bzadmin-content">
<xsl:if test="f:logs-view(.) = ''">
<section>
  <xsl:choose>
    <xsl:when test="no-recent-logs">
      <p class="callout">Recent events need logback: the logging framework of this application is <code><xsl:value-of select="no-recent-logs/@backend"/></code><xsl:if test="no-recent-logs/@version"> (version <xsl:value-of select="no-recent-logs/@version"/>)</xsl:if>.
      The log files listed in the global property <code>berlioz.admin.logs</code> can still be read.</p>
    </xsl:when>
    <xsl:when test="recent-logs">
      <xsl:apply-templates select="recent-logs" mode="bzadmin-recent"/>
    </xsl:when>
  </xsl:choose>
</section>
</xsl:if>
</xsl:template>

<!--
  What is captured, at the capture threshold. Replaced with the events when they are refreshed or the
  threshold changes (#recent-threshold-note).
-->
<xsl:template match="recent-logs" mode="bzadmin-recent-threshold-note">
  <span id="recent-threshold-note">
    <xsl:choose>
      <xsl:when test="@threshold = 'OFF'">Capture is off</xsl:when>
      <xsl:when test="@threshold = 'ERROR'">Errors logged by the application, kept in memory</xsl:when>
      <xsl:otherwise>Events logged at <b><xsl:value-of select="@threshold"/></b> or above, kept in memory</xsl:otherwise>
    </xsl:choose>
  </span>
</xsl:template>

<!--
  The recent events, the most recent first, their capture threshold and the level of the application
-->
<xsl:template match="recent-logs" mode="bzadmin-recent">
  <xsl:variable name="levels" select="('TRACE', 'DEBUG', 'INFO', 'WARN', 'ERROR', 'OFF')"/>
  <xsl:apply-templates select="." mode="bzadmin-recent-key-metrics">
    <xsl:with-param name="levels" select="$levels"/>
  </xsl:apply-templates>
  <!-- What is captured, with the explanation in a popover and the feedback on the threshold, and Refresh on the right -->
  <p class="recent-events-note">
    <xsl:apply-templates select="." mode="bzadmin-recent-threshold-note"/>
    <button type="button" class="info-button link-button" popovertarget="recent-info-capture" aria-label="About the recent events"><svg-icon name="info-circle"/></button>
    <button type="button" data-href="{f:to-path('/bzadmin/logs/recent')}" id="refresh-events" class="button hollow"><svg-icon name="refresh"/> Refresh</button>
  </p>
  <div id="recent-info-capture" class="info-popover" popover="">
    <p>Captured from <xsl:value-of select="@backend"/><xsl:if test="@version"><xsl:text> </xsl:text><xsl:value-of select="@version"/></xsl:if> by an appender that bzadmin attaches to the root logger, and kept in memory: they are lost when the application restarts, and events of loggers that are not additive do not reach it.</p>
    <p>The capture threshold selects which of the events that the application logs are kept here; it does not change what the application logs. The levels of its loggers decide that: with the root logger at INFO and a logger set to DEBUG, a DEBUG threshold captures the DEBUG events of that logger, and of the loggers that inherit its level, but no others. <a href="{f:to-path('/bzadmin/logs')}?view=config">See the levels of the loggers</a>.</p>
  </div>
  <p id="recent-info-capacity" class="info-popover" popover="">The events captured since the application started, of which <xsl:value-of select="if (@capacity) then concat('the last ', @capacity) else 'only the most recent'"/> are kept, set by the global property <code>berlioz.admin.logs.recent-capacity</code> (1 to 4096).</p>
  <!-- The controls -->
  <div class="panel recent-events-panel">
    <div class="recent-events-toolbar">
      <!-- Shown by bzadmin-logs.js, which filters the rows: without script, it would do nothing -->
      <div class="events-filter" hidden="hidden">
        <label for="filter-events">Filter events</label>
        <input type="search" id="filter-events" maxlength="256" autocomplete="off" spellcheck="false" aria-describedby="filter-events-status"/>
        <label class="events-filter-problems"><input type="checkbox" role="switch" id="filter-events-problems" autocomplete="off" aria-describedby="filter-events-status"/> Only warnings and errors</label>
        <span id="filter-events-status" class="events-filter-status" role="status"/>
      </div>
      <form id="set-threshold" action="{f:xml-url('/bzadmin/api/logs/recent/threshold')}" method="post">
        <label for="threshold-level">Capture threshold</label>
        <select id="threshold-level" name="threshold">
          <xsl:variable name="threshold" select="@threshold"/>
          <xsl:for-each select="$levels">
            <option value="{.}"><xsl:if test=". = $threshold"><xsl:attribute name="selected">selected</xsl:attribute></xsl:if><xsl:value-of select="if (. = 'INFO') then 'INFO (default)' else ."/></option>
          </xsl:for-each>
        </select>
        <button type="submit" class="button">Change<span class="visually-hidden"> capture threshold</span></button>
      </form>
    </div>
  </div>
  <!--
    The events by time and level: drawn, described and shown by bzadmin-logs.js from the rows of the table,
    so that it follows the filters, closed until opened; with the time of the server when they were read and its offset from UTC
  -->
  <section id="events-chart" class="panel events-chart" hidden="hidden" aria-labelledby="events-chart-title"
           data-now="{format-number((current-dateTime() - xs:dateTime('1970-01-01T00:00:00Z')) div xs:dayTimeDuration('PT0.001S'), '0')}"
           data-offset="{timezone-from-dateTime(current-dateTime()) div xs:dayTimeDuration('PT1M')}" data-captured="{@captured}">
    <details>
      <summary><h2 id="events-chart-title">Events over time</h2></summary>
      <bar-chart role="img" aria-label="Recent log events by time and level" aria-describedby="events-chart-note" aria-details="events-table" unit="events"/>
      <p id="events-chart-note" class="muted"/>
    </details>
  </section>
  <div class="table-scroll" tabindex="0" role="group" aria-label="Recent log events"><sortable-table>
  <table id="events-table" class="basic-table events is-panel" aria-label="Recent log events">
    <thead>
      <tr>
        <th class="time">Time</th>
        <th>Logger</th>
        <th class="level">Level</th>
        <th>Message</th>
      </tr>
    </thead>
    <tbody>
      <xsl:for-each select="reverse(event)">
        <tr class="{lower-case(@level)}">
          <td data-sort="{@timestamp}"><xsl:sequence select="f:last-modified(@datetime)"/></td>
          <td title="{@logger} ({@thread})"><xsl:sequence select="f:abbr-classname(@logger)"/></td>
          <td data-sort="{index-of($levels, @level)}">
            <svg-icon title="{@level}">
              <xsl:attribute name="name">
              <xsl:choose>
                <xsl:when test="@level = ('TRACE', 'DEBUG')">info</xsl:when>
                <xsl:when test="@level = 'INFO'" >info-circle</xsl:when>
                <xsl:when test="@level = 'WARN'" >warning</xsl:when>
                <xsl:when test="@level = 'ERROR'">error</xsl:when>
              </xsl:choose>
              </xsl:attribute>
            </svg-icon>
          </td>
          <td>
            <xsl:value-of select="@message"/>
            <xsl:if test="throwable">
            <details class="throwable">
              <summary><xsl:value-of select="throwable/@class"/><xsl:if test="throwable/@message">: <xsl:value-of select="throwable/@message"/></xsl:if></summary>
              <pre><xsl:apply-templates select="throwable" mode="bzadmin-recent"/></pre>
            </details>
            </xsl:if>
          </td>
        </tr>
      </xsl:for-each>
    </tbody>
  </table>
  </sortable-table></div>
</xsl:template>

<!--
  A throwable and its causes, as Java prints them
-->
<xsl:template match="throwable|cause" mode="bzadmin-recent">
  <xsl:if test="self::cause">Caused by: <xsl:value-of select="@class"/><xsl:if test="@message">: <xsl:value-of select="@message"/></xsl:if><xsl:text>&#xA;</xsl:text></xsl:if>
  <xsl:for-each select="step">
    <xsl:text>    at </xsl:text><xsl:value-of select="."/><xsl:text>&#xA;</xsl:text>
  </xsl:for-each>
  <xsl:if test="@omitted"><xsl:text>    ... </xsl:text><xsl:value-of select="@omitted"/> more<xsl:text>&#xA;</xsl:text></xsl:if>
  <xsl:apply-templates select="cause" mode="bzadmin-recent"/>
</xsl:template>

<!--
  Whether a line of a log file was printed by Berlioz on the console, as it starts or stops, when the
  file captures the standard output.

  @param line The line
-->
<xsl:function name="f:is-berlioz-line" as="xs:boolean">
  <xsl:param name="line" as="element(line)"/>
  <xsl:sequence select="matches($line, '^\[BERLIOZ_[A-Z]+\]')"/>
</xsl:function>

<!--
  The class of a line of a log file: its level, or for a line without one, such as a stack trace, the
  level of the line it follows. The lines of Berlioz have the level of their own status only: they neither
  take the level of the lines before them nor give theirs to the lines after.

  @param line The line
-->
<xsl:function name="f:log-line-class" as="xs:string">
  <xsl:param name="line" as="element(line)"/>
  <xsl:choose>
    <xsl:when test="f:is-berlioz-line($line)">
      <!-- The status follows the prefix; the legacy console has '(!)' and 'Section: FAIL' -->
      <xsl:variable name="message" select="replace($line, '^\[BERLIOZ_[A-Z]+\]\s*', '')"/>
      <xsl:sequence select="if (matches($message, '^(FAIL\s|[A-Za-z]+: FAIL|(Berlioz f|F)ailed to )')) then 'error'
                       else if (matches($message, '^(WARN\s|([A-Za-z]+: )?\(!\))')) then 'warn'
                       else ''"/>
    </xsl:when>
    <xsl:when test="$line/@level"><xsl:sequence select="lower-case($line/@level)"/></xsl:when>
    <xsl:otherwise>
      <xsl:variable name="previous" select="$line/preceding-sibling::line[@level or f:is-berlioz-line(.)][1]"/>
      <xsl:sequence select="if ($previous[not(f:is-berlioz-line(.))]) then lower-case($previous/@level) else ''"/>
    </xsl:otherwise>
  </xsl:choose>
</xsl:function>

<!--
  Displays the last lines of a log file
-->
<xsl:template match="content[@name='logs-raw']" mode="bzadmin-content">
<section id="log-content">
  <div class="rawlog-heading">
  <h2>Raw log: <xsl:choose>
    <!-- A link by name, to bookmark -->
    <xsl:when test="log"><a href="{f:to-path('/bzadmin/logs/raw')}?name={encode-for-uri(log/@name)}"><i><xsl:value-of select="log/@name"/></i></a></xsl:when>
    <xsl:otherwise><i><xsl:value-of select="no-log/@name"/></i></xsl:otherwise>
  </xsl:choose></h2>
  <!-- Shown by the script, which applies and remembers the width and the size -->
  <xsl:if test="log">
  <div class="rawlog-options" hidden="hidden">
    <label class="rawlog-wide"><input type="checkbox" role="switch" id="rawlog-wide" autocomplete="off"/> Full width</label>
    <label>Text size
      <select id="rawlog-size" autocomplete="off">
        <option value="default">Default</option>
        <option value="smaller">Smaller</option>
        <option value="smallest">Smallest</option>
      </select>
    </label>
  </div>
  </xsl:if>
  </div>
  <xsl:if test="no-log[@reason = 'busy']">
  <div class="alert callout">
    <p><svg-icon name="warning"/> Too many log files are being read: try again in a moment.</p>
  </div>
  </xsl:if>
  <xsl:if test="no-log[not(@reason)]">
  <div class="alert callout">
    <p><svg-icon name="warning"/> No such log file: it may have been deleted or renamed.</p>
  </div>
  </xsl:if>
  <xsl:if test="log">
  <!-- Hidden when the first line is the first of the file: the page shows it when it drops lines -->
  <form id="earlier-log" action="{f:to-path('/bzadmin/logs/raw')}">
    <xsl:if test="not(log/@before)"><xsl:attribute name="hidden">hidden</xsl:attribute></xsl:if>
    <input type="hidden" name="id" value="{log/@id}"/>
    <input type="hidden" name="before" value="{log/@before}"/>
    <p>
      <span>Earlier lines of the log file are not shown<xsl:if test="log/@before and not(log/line[1]/@n)"> (line numbers are not available for large files)</xsl:if>.</span>
      <button type="submit" class="button hollow"><svg-icon name="arrow-up"/> Show earlier lines</button>
    </p>
  </form>
  </xsl:if>
  <xsl:if test="log/@truncated = 'true' and not(log/@before)">
  <div class="alert callout">
    <p><svg-icon name="warning"/> Only the last <xsl:value-of select="f:count(count(log/line))"/> lines of this log file are shown.</p>
  </div>
  </xsl:if>
  <xsl:apply-templates select="log[@compressed = 'true']" mode="bzadmin-logs-archive"/>
  <!-- One span per line, followed by a line feed, so that a selection copies the text alone: the line numbers are generated content -->
  <pre class="rawlog" data-reset="{log/@reset = 'true'}"><code><xsl:for-each select="descendant::line">
    <span class="{f:log-line-class(.)}" data-position="{@position}">
      <xsl:if test="@n"><xsl:attribute name="data-n" select="@n"/></xsl:if>
      <xsl:if test="@incomplete = 'true'"><xsl:attribute name="data-incomplete">true</xsl:attribute></xsl:if>
      <xsl:choose>
        <!-- The prefix in its own colour, so that the lines of Berlioz stand out -->
        <xsl:when test="f:is-berlioz-line(.)"><span class="berlioz-prefix"><xsl:value-of select="concat(substring-before(., ']'), ']')"/></span><xsl:value-of select="substring-after(., ']')"/></xsl:when>
        <xsl:otherwise><xsl:value-of select="text()"/></xsl:otherwise>
      </xsl:choose>
    </span><xsl:text>&#xA;</xsl:text>
  </xsl:for-each></code></pre>
  <!-- Below the lines, where the new lines are added -->
  <xsl:if test="log[not(@compressed = 'true')]">
  <form id="follow-log" action="{f:to-path('/bzadmin/logs/raw')}">
    <input type="hidden" name="id" value="{log/@id}"/>
    <input type="hidden" name="cursor" value="{log/@cursor}"/>
    <p><button type="submit" class="button hollow"><svg-icon name="refresh"/> Show new lines</button></p>
  </form>
  </xsl:if>
  </section>
</xsl:template>

<!--
  A compressed log file: what was read of the archive, and why reading stopped before its end. An
  archive does not change, so it has no new lines to show.
-->
<xsl:template match="log" mode="bzadmin-logs-archive">
  <xsl:variable name="last" select="line[last()]/@n"/>
  <p class="muted" id="log-archive">A compressed archive, read from its start: <xsl:value-of select="f:size(@size)"/> on disk<xsl:if
    test="@uncompressed-size">, <xsl:value-of select="f:size(@uncompressed-size)"/> uncompressed</xsl:if>.</p>
  <xsl:if test="@stopped">
  <div class="alert callout">
    <p><svg-icon name="warning"/><xsl:text> </xsl:text>
    <xsl:choose>
      <xsl:when test="@stopped = 'invalid' and not(line)">This file cannot be read as gzip: it is not a gzip archive, or it is corrupt.</xsl:when>
      <xsl:when test="@stopped = 'invalid'">The archive is corrupt after line <xsl:value-of select="$last"/>: the lines shown end there, not at the end of the archive.</xsl:when>
      <xsl:when test="@stopped = 'ends-early' and not(line)">The archive ends before its first line: it may still be being compressed, or it was cut short.</xsl:when>
      <xsl:when test="@stopped = 'ends-early'">The archive ends early: it may still be being compressed, or it was cut short. The lines shown end at line <xsl:value-of select="$last"/>.</xsl:when>
      <xsl:when test="@stopped = 'output-limit'">Reading stopped after <xsl:value-of select="f:size(@read)"/> of uncompressed text, the limit of a read: the lines shown end at line <xsl:value-of select="$last"/>, not at the end of the archive.</xsl:when>
      <xsl:otherwise>Reading stopped at the limit of compressed data read, after <xsl:value-of select="f:size(@read)"/> of uncompressed text: the lines shown end at line <xsl:value-of select="$last"/>, not at the end of the archive.</xsl:otherwise>
    </xsl:choose>
    <xsl:if test="@reported-size"> The archive reports <xsl:value-of select="f:size(@reported-size)"/> uncompressed.</xsl:if>
    </p>
  </div>
  </xsl:if>
</xsl:template>

<!--
  Whether the name of a log file suggests a request log ('request' or 'access', any case): the Files
  view links it to the Requests view. Any file can be analysed from that view.
-->
<xsl:function name="f:request-log-name" as="xs:boolean">
  <xsl:param name="name" as="xs:string"/>
  <xsl:sequence select="matches($name, 'request|access', 'i')"/>
</xsl:function>

<!--
  The Requests view: a form to select a log file and the filters, and the analysis of the file as a
  request log in #request-log
-->
<xsl:template match="content[@name='logs-requests']" mode="bzadmin-content">
  <xsl:variable name="root" select="root()/root"/>
  <xsl:variable name="files" select="$root/content[@name='logs-files']/log-files"/>
  <xsl:variable name="parameters" select="$root/header/http-parameters/parameter"/>
  <xsl:variable name="id" select="string((request-log/@id, no-log/@id, $parameters[@name = 'id'])[1])"/>
  <xsl:variable name="rows" select="string(($parameters[@name = 'rows'])[1])"/>
  <xsl:variable name="request-files" select="$files/descendant::log-file[f:request-log-name(@name)]"/>
  <!-- Every log file, when asked, when none is named as a request log, or when the file selected is not -->
  <xsl:variable name="all" select="$parameters[@name = 'all'] = 'true' or empty($request-files)
                                   or ($id != '' and not($request-files[@id = $id]) and exists($files/descendant::log-file[@id = $id]))"/>
  <div id="request-log-view">
  <section class="panel">
    <xsl:choose>
      <xsl:when test="$files/descendant::log-file">
        <form id="request-log-form" class="request-log-form" action="{f:to-path('/bzadmin/logs/requests')}">
          <div class="request-log-file">
            <div class="request-log-file-label">
              <label for="request-log-file">Log file</label>
              <button type="button" class="info-button link-button" popovertarget="request-log-about" aria-label="About request logs"><svg-icon name="info-circle"/></button>
            </div>
            <div class="request-log-file-choice">
              <select id="request-log-file" name="id">
                <xsl:apply-templates select="$files" mode="bzadmin-logs-options">
                  <xsl:with-param name="selected" select="$id"/>
                  <xsl:with-param name="requests-only" select="not($all)"/>
                </xsl:apply-templates>
              </select>
              <label class="request-log-all"><input type="checkbox" role="switch" id="request-log-all" name="all" value="true">
                <xsl:if test="$all"><xsl:attribute name="checked">checked</xsl:attribute></xsl:if>
                <xsl:if test="empty($request-files)"><xsl:attribute name="disabled">disabled</xsl:attribute></xsl:if>
              </input> Show all log files</label>
            </div>
            <div id="request-log-about" class="info-popover" popover="">
              <p>A log file read as a request log, in the extended NCSA format that Jetty writes by default (<code>CustomRequestLog</code>), or the NCSA format: the counts of the requests that match the filters, and the most recent of them.</p>
              <p>Only the files whose name contains <code>request</code> or <code>access</code> are listed, unless all log files are shown. Jetty names its request logs <code>yyyy_mm_dd.request.log</code>: list their directory in the global property <code>berlioz.admin.logs</code>.</p>
            </div>
          </div>
          <div class="request-log-filters">
            <div>
              <label for="request-status">Status</label>
              <input type="text" id="request-status" name="status" maxlength="128" placeholder="4xx,500" autocomplete="off" spellcheck="false" value="{$parameters[@name = 'status'][1]}"/>
            </div>
            <div>
              <label for="request-ip">Client address or range</label>
              <input type="text" id="request-ip" name="ip" maxlength="64" placeholder="203.0.113.0/24" autocomplete="off" spellcheck="false" value="{$parameters[@name = 'ip'][1]}"/>
            </div>
            <div>
              <label for="request-agent">User Agent contains</label>
              <input type="text" id="request-agent" name="agent" maxlength="256" autocomplete="off" spellcheck="false" value="{$parameters[@name = 'agent'][1]}"/>
            </div>
            <div class="request-log-submit">
              <!-- The number of requests shown is kept from the address: 1000 unless given -->
              <xsl:if test="$rows = ('5000', '10000')"><input type="hidden" name="rows" value="{$rows}"/></xsl:if>
              <a id="request-log-clear" class="button hollow" href="{f:to-path('/bzadmin/logs/requests')}{if ($id != '') then concat('?id=', encode-for-uri($id)) else ''}">Clear<span class="visually-hidden"> filters</span></a>
              <button type="submit" id="request-log-submit" class="button">Analyse<span class="visually-hidden"> requests</span></button>
            </div>
            <!-- The filters usually set from a link of the counts: open when one of them is set -->
            <xsl:variable name="more" select="$parameters[@name = ('method', 'path', 'agent-group', 'hour', 'referer-host', 'referer')][normalize-space() != '']"/>
            <details class="request-log-more">
              <xsl:if test="$more"><xsl:attribute name="open">open</xsl:attribute></xsl:if>
              <summary>More filters<xsl:if test="$more"><span class="muted"> (<xsl:value-of select="count($more)"/> set)</span></xsl:if></summary>
              <div class="request-log-more-fields">
                <div>
                  <label for="request-method">Method</label>
                  <input type="text" id="request-method" name="method" maxlength="256" placeholder="POST" autocomplete="off" spellcheck="false" aria-describedby="request-method-hint" value="{$parameters[@name = 'method'][1]}"/>
                  <span id="request-method-hint" class="visually-hidden">Methods separated by commas; a hyphen for requests without a method.</span>
                </div>
                <div>
                  <label for="request-path">Path</label>
                  <input type="text" id="request-path" name="path" maxlength="1024" placeholder="/wp-admin/* or *.php" autocomplete="off" spellcheck="false" aria-describedby="request-path-hint" value="{$parameters[@name = 'path'][1]}"/>
                  <span id="request-path-hint" class="visually-hidden">Without the query. End with an asterisk for every path that starts with it; start with an asterisk for every path that ends with it, such as a file extension; both for every path that contains it.</span>
                </div>
                <div>
                  <label for="request-agent-group">User Agent group</label>
                  <input type="text" id="request-agent-group" name="agent-group" maxlength="256" placeholder="Chrome 120 on macOS" autocomplete="off" spellcheck="false" value="{$parameters[@name = 'agent-group'][1]}"/>
                </div>
                <div class="request-log-more-row">
                  <label for="request-referer-host">Referrer host</label>
                  <input type="text" id="request-referer-host" name="referer-host" maxlength="256" placeholder="www.google.com" autocomplete="off" spellcheck="false" aria-describedby="request-referer-host-hint" value="{$parameters[@name = 'referer-host'][1]}"/>
                  <span id="request-referer-host-hint" class="visually-hidden">Without the port; a hyphen for requests without a referrer.</span>
                </div>
                <div>
                  <label for="request-referer">Referrer</label>
                  <input type="text" id="request-referer" name="referer" maxlength="1024" placeholder="https://example.org/*" autocomplete="off" spellcheck="false" aria-describedby="request-referer-hint" value="{$parameters[@name = 'referer'][1]}"/>
                  <span id="request-referer-hint" class="visually-hidden">The whole referrer. End with an asterisk for every referrer that starts with it; start with an asterisk for every referrer that ends with it; both for every referrer that contains it; a hyphen for requests without a referrer.</span>
                </div>
                <div>
                  <label for="request-hour">Hour</label>
                  <xsl:variable name="hour" select="normalize-space($parameters[@name = 'hour'][1])"/>
                  <select id="request-hour" name="hour">
                    <option value="">All day</option>
                    <xsl:for-each select="0 to 23">
                      <option value="{.}">
                        <xsl:if test="$hour != '' and $hour castable as xs:integer and xs:integer($hour) = current()"><xsl:attribute name="selected">selected</xsl:attribute></xsl:if>
                        <xsl:value-of select="f:request-hour(.)"/>
                      </option>
                    </xsl:for-each>
                  </select>
                </div>
              </div>
            </details>
          </div>
        </form>
      </xsl:when>
      <xsl:otherwise>
        <p>No log files: list their directories or files in the global property <code>berlioz.admin.logs</code>.</p>
      </xsl:otherwise>
    </xsl:choose>
  </section>
  <section id="request-log">
    <!-- No file selected: nothing to say -->
    <xsl:apply-templates select="no-log[not(@reason = 'no-file')]" mode="bzadmin-request-log"/>
    <xsl:apply-templates select="request-log" mode="bzadmin-request-log"/>
  </section>
  </div>
</xsl:template>

<!-- Why a log file could not be analysed -->
<xsl:template match="no-log" mode="bzadmin-request-log">
  <div class="alert callout">
    <p><svg-icon name="warning"/><xsl:text> </xsl:text>
    <xsl:choose>
      <xsl:when test="@reason = 'busy'">Too many log files are being read: try again in a moment.</xsl:when>
      <xsl:when test="@reason = 'invalid-filter' and @parameter = 'status'">The status filter is not valid: give status codes or classes separated by commas, such as <code>404</code> or <code>4xx,500</code>, at most <xsl:value-of select="16"/>.</xsl:when>
      <xsl:when test="@reason = 'invalid-filter' and @parameter = 'ip'">The address filter is not valid: give an IPv4 or IPv6 address, such as <code>203.0.113.7</code>, or a range, such as <code>203.0.113.0/24</code> or <code>2001:db8::/48</code>.</xsl:when>
      <xsl:when test="@reason = 'invalid-filter' and @parameter = 'hour'">The hour filter is not valid: give an hour from <code>0</code> to <code>23</code>.</xsl:when>
      <xsl:when test="@reason = 'invalid-filter' and @parameter = 'method'">The method filter is not valid: give methods separated by commas, such as <code>POST</code> or <code>GET,HEAD</code>, or <code>-</code> for requests without a method, at most <xsl:value-of select="16"/>.</xsl:when>
      <xsl:when test="@reason = 'invalid-filter' and @parameter = 'path'">The path filter is not valid: it has more than <xsl:value-of select="1024"/> characters.</xsl:when>
      <xsl:when test="@reason = 'invalid-filter' and @parameter = 'referer'">The referrer filter is not valid: it has more than <xsl:value-of select="1024"/> characters.</xsl:when>
      <xsl:when test="@reason = 'invalid-filter' and @parameter = 'referer-host'">The referrer host filter is not valid: it has more than 256 characters.</xsl:when>
      <xsl:when test="@reason = 'invalid-filter' and @parameter = 'agent-group'">The User Agent group filter is not valid: it has more than 256 characters.</xsl:when>
      <xsl:when test="@reason = 'invalid-filter'">The User Agent filter is not valid: it has more than 256 characters.</xsl:when>
      <xsl:otherwise>No such log file: it may have been deleted or renamed.</xsl:otherwise>
    </xsl:choose></p>
  </div>
</xsl:template>

<!--
  A link to the Requests view of the same file with the same filters, one of them replaced

  @param name  The filter to replace: 'status', 'ip', 'agent', 'agent-group', 'path', 'method', 'hour', 'referer-host' or 'referer'
  @param value Its value
-->
<xsl:function name="f:request-url" as="xs:string">
  <xsl:param name="log" as="element(request-log)"/>
  <xsl:param name="name" as="xs:string"/>
  <xsl:param name="value" as="xs:string"/>
  <xsl:variable name="parameters" as="xs:string*">
    <xsl:sequence select="concat('id=', $log/@id)"/>
    <xsl:for-each select="('status', 'ip', 'path', 'agent', 'agent-group', 'method', 'hour', 'referer-host', 'referer')">
      <xsl:variable name="filter" select="."/>
      <xsl:variable name="v" select="if ($filter = $name) then $value else string($log/filter/@*[name() = $filter])"/>
      <xsl:if test="$v != ''"><xsl:sequence select="concat($filter, '=', encode-for-uri($v))"/></xsl:if>
    </xsl:for-each>
    <xsl:if test="$log/rows/@requested != '1000'"><xsl:sequence select="concat('rows=', $log/rows/@requested)"/></xsl:if>
  </xsl:variable>
  <xsl:sequence select="concat(f:to-path('/bzadmin/logs/requests'), '?', string-join($parameters, '&amp;'))"/>
</xsl:function>

<!-- A time of a request log, as written in it: '2026-12-09 23:59:41' -->
<xsl:function name="f:request-time" as="xs:string">
  <xsl:param name="time" as="xs:string"/>
  <xsl:sequence select="concat(substring($time, 1, 10), ' ', substring($time, 12, 8))"/>
</xsl:function>

<!--
  The colour slot of a status code, as in the chart of the status classes: 1 to 4 for 2xx to 5xx, 5
  for the others
-->
<xsl:function name="f:status-slot" as="xs:integer">
  <xsl:param name="code"/>
  <xsl:variable name="class" select="xs:integer(number($code) idiv 100)"/>
  <xsl:sequence select="if ($class ge 2 and $class le 5) then $class - 1 else 5"/>
</xsl:function>

<!-- A share of the requests that match: '12.5%' -->
<xsl:function name="f:request-share" as="xs:string">
  <xsl:param name="count"/>
  <xsl:param name="log" as="element(request-log)"/>
  <xsl:sequence select="if (number($log/@matched) gt 0) then f:to-percent(number($count) div number($log/@matched)) else '—'"/>
</xsl:function>

<!--
  The analysis of a log file: what was read, the counts and the most recent requests
-->
<xsl:template match="request-log" mode="bzadmin-request-log">
  <xsl:variable name="log" select="."/>
  <h2>Requests: <a href="{f:to-path('/bzadmin/logs/raw')}?id={@id}"><i><xsl:value-of select="@name"/></i></a></h2>
  <xsl:apply-templates select="." mode="bzadmin-request-metrics"/>
  <xsl:apply-templates select="." mode="bzadmin-request-coverage"/>
  <xsl:if test="number(@recognized) gt 0">
    <xsl:apply-templates select="filter[@*]" mode="bzadmin-request-filters"><xsl:with-param name="log" select="$log"/></xsl:apply-templates>
    <xsl:choose>
      <xsl:when test="@matched = '0'">
        <p class="info callout">No request matches the filters.</p>
      </xsl:when>
      <xsl:otherwise>
        <div class="request-counts">
          <xsl:apply-templates select="hours[hour]" mode="bzadmin-request-counts"><xsl:with-param name="log" select="$log"/></xsl:apply-templates>
          <xsl:apply-templates select="statuses" mode="bzadmin-request-counts"><xsl:with-param name="log" select="$log"/></xsl:apply-templates>
          <xsl:apply-templates select="addresses" mode="bzadmin-request-clients"><xsl:with-param name="log" select="$log"/></xsl:apply-templates>
          <xsl:apply-templates select="agents[* or @overflow = 'true']" mode="bzadmin-request-counts"><xsl:with-param name="log" select="$log"/></xsl:apply-templates>
          <xsl:apply-templates select="paths[* or @overflow = 'true']" mode="bzadmin-request-paths"><xsl:with-param name="log" select="$log"/></xsl:apply-templates>
          <xsl:apply-templates select="referers[* or @overflow = 'true']" mode="bzadmin-request-referers"><xsl:with-param name="log" select="$log"/></xsl:apply-templates>
        </div>
        <xsl:apply-templates select="rows" mode="bzadmin-request-rows"><xsl:with-param name="log" select="$log"/></xsl:apply-templates>
      </xsl:otherwise>
    </xsl:choose>
  </xsl:if>
</xsl:template>

<!--
  The filters in effect, each with a link that removes it (the same view with the others), and with
  more than one, a link that removes them all
-->
<xsl:template match="filter" mode="bzadmin-request-filters">
  <xsl:param name="log" as="element(request-log)"/>
  <div class="request-filters">
    <span id="request-filters-label" class="request-filters-label">Filtered by</span>
    <!-- role="list": Safari drops the semantics of a list without markers -->
    <ul class="request-filter-list" role="list" aria-labelledby="request-filters-label">
      <xsl:for-each select="@*">
        <xsl:variable name="label" select="f:request-filter-label(name())"/>
        <li class="request-filter">
          <span class="request-filter-name"><xsl:value-of select="$label"/></span><xsl:text> </xsl:text>
          <code><xsl:value-of select="if (name() = 'hour' and . castable as xs:integer) then f:request-hour(xs:integer(.)) else string(.)"/></code>
          <a class="request-filter-remove" href="{f:request-url($log, name(), '')}" title="Remove this filter"><svg-icon name="close"/><span class="visually-hidden">Remove the <xsl:value-of select="if (starts-with($label, 'User Agent')) then $label else lower-case($label)"/> filter</span></a>
        </li>
      </xsl:for-each>
    </ul>
    <xsl:if test="count(@*) gt 1">
      <a class="request-filters-clear" href="{f:to-path('/bzadmin/logs/requests')}?id={$log/@id}{if ($log/rows/@requested != '1000') then concat('&amp;rows=', $log/rows/@requested) else ''}">Show every request</a>
    </xsl:if>
  </div>
</xsl:template>

<!-- An hour of the day, from 0 to 23, as the period it is: '14:00–15:00' -->
<xsl:function name="f:request-hour" as="xs:string">
  <xsl:param name="hour" as="xs:integer"/>
  <xsl:sequence select="concat(format-number($hour, '00'), ':00–', format-number($hour + 1, '00'), ':00')"/>
</xsl:function>

<!-- The name of a filter as the page shows it: 'ip' as 'Client' -->
<xsl:function name="f:request-filter-label" as="xs:string">
  <xsl:param name="name" as="xs:string"/>
  <xsl:sequence select="if ($name = 'ip') then 'Client' else if ($name = 'agent') then 'User Agent' else if ($name = 'agent-group') then 'User Agent group'
      else if ($name = 'path') then 'Path' else if ($name = 'method') then 'Method' else if ($name = 'hour') then 'Hour' else if ($name = 'referer-host') then 'Referrer host'
      else if ($name = 'referer') then 'Referrer' else if ($name = 'status') then 'Status' else $name"/>
</xsl:function>

<!-- The name of a format as the page shows it: 'extended-ncsa' as 'Extended NCSA' -->
<xsl:function name="f:request-format-label" as="xs:string">
  <xsl:param name="name" as="xs:string"/>
  <xsl:sequence select="if ($name = 'extended-ncsa') then 'Extended NCSA' else if ($name = 'ncsa') then 'NCSA' else $name"/>
</xsl:function>

<!-- The requests that match, the most common format with the lines in no format or in another, the period and what was read -->
<xsl:template match="request-log" mode="bzadmin-request-metrics">
  <xsl:variable name="first" select="string(@first)"/>
  <xsl:variable name="last" select="string(@last)"/>
  <xsl:variable name="format" select="formats/format[1]"/>
  <xsl:variable name="other-formats" select="sum(formats/format[position() gt 1]/@count)"/>
  <xsl:variable name="unrecognized" select="number((@unrecognized, 0)[1])"/>
  <dl class="key-metrics" id="request-metrics">
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Requests'"/>
      <xsl:with-param name="value" select="f:count(@matched)"/>
      <xsl:with-param name="detail" select="if (filter/@*) then concat('Match, of ', f:count(@recognized), ' read') else concat('Of ', f:count(@lines), if (@lines = '1') then ' line read' else ' lines read')"/>
    </xsl:call-template>
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Format'"/>
      <xsl:with-param name="value" select="$format/f:request-format-label(@name)"/>
      <xsl:with-param name="detail" select="if ($unrecognized gt 0 and $other-formats gt 0) then concat(f:count($unrecognized), ' unrecognized, ', f:count($other-formats), ' in another format')
                                           else if ($unrecognized gt 0) then concat(f:count($unrecognized), if ($unrecognized = 1) then ' unrecognized line' else ' unrecognized lines')
                                           else if ($other-formats gt 0) then concat(f:count($other-formats), if ($other-formats = 1) then ' line' else ' lines', ' in another format')
                                           else if ($format/@name = 'extended-ncsa') then 'With referrer and User Agent'
                                           else if ($format/@name = 'ncsa') then 'Without referrer or User Agent' else ()"/>
    </xsl:call-template>
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Period'"/>
      <xsl:with-param name="value" select="if ($first != '') then concat(substring($first, 12, 5), ' – ', substring($last, 12, 5)) else ()"/>
      <xsl:with-param name="detail" select="if ($first = '') then () else if (substring($first, 1, 10) = substring($last, 1, 10)) then substring($first, 1, 10)
                                           else concat(substring($first, 1, 10), ' to ', substring($last, 1, 10))"/>
    </xsl:call-template>
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Read'"/>
      <xsl:with-param name="value" select="f:size(@read)"/>
      <xsl:with-param name="detail" select="if (@partial = 'true') then concat('The last part, of ', f:size(@size))
                                           else if (@stopped) then 'Not to the end of the archive'
                                           else if (@compressed = 'true') then 'The whole archive, uncompressed' else 'The whole file'"/>
      <xsl:with-param name="warning" select="@partial = 'true' or exists(@stopped)"/>
    </xsl:call-template>
  </dl>
</xsl:template>

<!-- Whether the host can raise the limit that an analysis reached -->
<xsl:template match="request-log" mode="bzadmin-request-limit">
  <xsl:choose>
    <xsl:when test="number(@limit) lt number(@limit-max)"> To read more, raise the global property <code>berlioz.admin.logs.analysis-limit</code>.</xsl:when>
    <xsl:when test="@limit"> This is the most that an analysis can read.</xsl:when>
  </xsl:choose>
</xsl:template>

<!-- What the counts cover, when not the whole file, and the lines not recognized -->
<xsl:template match="request-log" mode="bzadmin-request-coverage">
  <xsl:if test="@partial = 'true'">
    <div class="warning callout">
      <p><svg-icon name="warning"/> The file is larger than a read allows: the counts cover its last <xsl:value-of select="f:size(@read)"/> of <xsl:value-of select="f:size(@size)"/><xsl:if test="@first">, from <xsl:value-of select="f:request-time(@first)"/></xsl:if>, not the whole file.<xsl:apply-templates select="." mode="bzadmin-request-limit"/></p>
    </div>
  </xsl:if>
  <xsl:if test="@stopped">
    <div class="warning callout">
      <p><svg-icon name="warning"/><xsl:text> </xsl:text>
      <xsl:choose>
        <xsl:when test="@stopped = 'invalid' and @lines = '0'">This file cannot be read as gzip: it is not a gzip archive, or it is corrupt.</xsl:when>
        <xsl:when test="@stopped = 'invalid'">The archive is corrupt after <xsl:value-of select="f:size(@read)"/>: the counts cover the requests before.</xsl:when>
        <xsl:when test="@stopped = 'ends-early'">The archive ends early: it may still be being compressed, or it was cut short. The counts cover the requests before.</xsl:when>
        <xsl:when test="@stopped = 'output-limit'">Reading stopped after <xsl:value-of select="f:size(@read)"/> of uncompressed text, the limit of a read: the counts cover the first part of the archive<xsl:if test="@last">, up to <xsl:value-of select="f:request-time(@last)"/></xsl:if>.</xsl:when>
        <xsl:otherwise>Reading stopped at the limit of compressed data read, after <xsl:value-of select="f:size(@read)"/> of uncompressed text: the counts cover the first part of the archive.</xsl:otherwise>
      </xsl:choose>
      <xsl:if test="@reported-size"> The archive reports <xsl:value-of select="f:size(@reported-size)"/> uncompressed.</xsl:if>
      <xsl:if test="@stopped = ('output-limit', 'input-limit')"><xsl:apply-templates select="." mode="bzadmin-request-limit"/></xsl:if></p>
    </div>
  </xsl:if>
  <xsl:if test="@recognized = '0'">
    <p class="warning callout"><xsl:value-of select="if (@lines = '0') then 'The file has no complete line.' else 'No line of this file is a request in the extended NCSA or NCSA format.'"/></p>
  </xsl:if>
  <xsl:if test="unrecognized-line">
    <details class="request-unrecognized">
      <summary><xsl:value-of select="if (count(unrecognized-line) = 1) then 'The line not recognized' else concat('The first ', count(unrecognized-line), ' lines not recognized')"/></summary>
      <pre class="rawlog"><code><xsl:for-each select="unrecognized-line"><span><xsl:if test="@n"><xsl:attribute name="data-n" select="@n"/></xsl:if><xsl:value-of select="."/></span><xsl:text>&#xA;</xsl:text></xsl:for-each></code></pre>
    </details>
  </xsl:if>
</xsl:template>

<!--
  The requests by status: a donut of the status classes, with the requests in its hole, each class always in the same colour,
  with the table of the codes as its key and accessible form. When every status is in one class from
  2xx to 5xx, such as with the filter 4xx, the chart shows the codes instead, the most common first
  in shades of the colour of the class: at most six slices, the sixth the other codes together.
-->
<xsl:template match="statuses" mode="bzadmin-request-counts">
  <xsl:param name="log" as="element(request-log)"/>
  <xsl:variable name="classes" select="('2xx', '3xx', '4xx', '5xx')"/>
  <xsl:variable name="counts" select="for $c in $classes return sum(status[@class = $c]/@count)"/>
  <xsl:variable name="other" select="sum(status[not(@class = $classes)]/@count)"/>
  <xsl:variable name="methods" select="../methods[* or @overflow = 'true']"/>
  <xsl:variable name="single" select="if (count(distinct-values(status/@class)) = 1 and status[1]/@class = $classes) then status[1] else ()"/>
  <xsl:variable name="ranked" as="element(status)*">
    <xsl:perform-sort select="status[$single]">
      <xsl:sort select="number(@count)" order="descending"/>
      <xsl:sort select="string(@code)"/>
    </xsl:perform-sort>
  </xsl:variable>
  <xsl:variable name="shown" select="if (count($ranked) le 6) then $ranked else $ranked[position() le 5]"/>
  <xsl:variable name="rest" select="sum($ranked[position() gt count($shown)]/@count)"/>
  <!-- The donut has the requests in its hole -->
  <xsl:variable name="donut" as="attribute()*">
    <xsl:attribute name="center" select="f:count($log/@matched)"/>
    <xsl:attribute name="center-label" select="if ($log/@matched = '1') then 'request' else 'requests'"/>
  </xsl:variable>
  <section class="panel request-statuses" aria-labelledby="request-statuses-title">
    <div class="request-clients-header">
      <h3 id="request-statuses-title">Status</h3>
      <xsl:if test="$methods">
        <fieldset class="request-clients-switch">
          <legend class="visually-hidden">Show the requests by</legend>
          <label><input type="radio" name="request-statuses" id="show-status-codes" value="statuses" checked="checked"/> Status</label>
          <label><input type="radio" name="request-statuses" id="show-status-methods" value="methods"/> Method</label>
        </fieldset>
      </xsl:if>
    </div>
    <div class="request-chart request-status-codes{if ($single) then concat(' is-single-class class-slot-', f:status-slot($single/@code)) else ''}">
      <xsl:choose>
        <xsl:when test="$single">
          <donut-chart values="{string-join((for $s in $shown return string($s/@count), if ($rest gt 0) then string($rest) else ()), ',')}"
                     labels="{string-join(($shown/string(@code), if ($rest gt 0) then concat('Other ', $single/@class) else ()), ',')}" aria-hidden="true"><xsl:sequence select="$donut"/></donut-chart>
        </xsl:when>
        <xsl:otherwise>
          <donut-chart values="{string-join((for $c in $counts return string($c), string($other)), ',')}" labels="2xx,3xx,4xx,5xx,Other" aria-hidden="true"><xsl:sequence select="$donut"/></donut-chart>
        </xsl:otherwise>
      </xsl:choose>
      <div class="table-scroll" tabindex="0" role="group" aria-label="Requests by status"><sortable-table>
      <table class="basic-table request-counts-table" aria-label="Requests by status">
        <thead><tr><th class="number">Status</th><th>Class</th><th class="number">Requests</th><th class="number">Share</th></tr></thead>
        <tbody>
          <xsl:for-each select="status">
            <xsl:sort select="number(@count)" order="descending"/>
            <xsl:variable name="slot" select="f:status-slot(@code)"/>
            <xsl:variable name="status" select="."/>
            <!-- The key of a code in its slice, when the chart shows the codes, else of its class -->
            <xsl:variable name="key" select="if ($single) then concat('shade-', min((for $i in 1 to count($ranked) return if ($ranked[$i] is $status) then $i else (), 6))) else concat('slot-', $slot)"/>
            <tr>
              <td class="number" data-sort="{@code}"><a href="{f:request-url($log, 'status', @code)}" title="Show only the requests with this status"><xsl:value-of select="@code"/></a></td>
              <td data-sort="{@class}"><span class="request-key {$key}"/><a href="{f:request-url($log, 'status', @class)}" title="Show only the requests with this class of status"><xsl:value-of select="if ($slot = 5) then concat(@class, ' (other)') else @class"/></a></td>
              <td class="number" data-sort="{@count}"><xsl:value-of select="f:count(@count)"/></td>
              <td class="number" data-sort="{@count}"><xsl:value-of select="f:request-share(@count, $log)"/></td>
            </tr>
          </xsl:for-each>
        </tbody>
      </table>
      </sortable-table></div>
    </div>
    <xsl:if test="$methods">
      <div class="request-status-methods">
        <xsl:apply-templates select="$methods" mode="bzadmin-request-count-table"><xsl:with-param name="log" select="$log"/></xsl:apply-templates>
      </div>
    </xsl:if>
  </section>
</xsl:template>

<!--
  The requests by hour over one day (that of the file, or of the last request) in the time zone of the
  server, every hour shown with its hour under its bar, each bar a stack of the status classes from
  5xx at the bottom; a switch shows the chart on a linear or a log scale, without script (two charts,
  radio buttons and :has in the CSS)
-->
<xsl:template match="hours" mode="bzadmin-request-counts">
  <xsl:param name="log" as="element(request-log)"/>
  <xsl:variable name="labels" select="for $h in hour return concat(substring($h/@start, 1, 10), ' ', substring($h/@start, 12, 5))"/>
  <xsl:variable name="classes" select="('5xx', '4xx', '3xx', '2xx')"/>
  <!-- The other classes on top, only when there are some -->
  <xsl:variable name="others" select="for $h in hour return number($h/@count) - sum(for $c in $classes return number(($h/@*[name() = concat('count-', $c)], 0)[1]))"/>
  <xsl:variable name="series" select="($classes, if (sum($others) gt 0) then 'Other' else ())"/>
  <xsl:variable name="stacks" select="string-join(for $i in 1 to count(hour) return string-join((for $c in $classes return string((hour[$i]/@*[name() = concat('count-', $c)], 0)[1]), if (sum($others) gt 0) then string($others[$i]) else ()), ','), ';')"/>
  <xsl:variable name="utc" select="if (@offset = 'Z') then 'UTC' else concat('UTC', @offset)"/>
  <!-- Each hour with requests selects its hour, on any day; the URLs have no spaces -->
  <xsl:variable name="links" select="string-join(for $h in hour return if (number($h/@count) gt 0) then f:request-url($log, 'hour', string(number(substring($h/@start, 12, 2)))) else '-', ' ')"/>
  <section class="panel request-hours" aria-labelledby="request-hours-title">
    <div class="request-clients-header">
      <h3 id="request-hours-title">By hour</h3>
      <fieldset class="request-clients-switch">
        <legend class="visually-hidden">Show the requests by hour on a</legend>
        <label><input type="radio" name="request-hours-scale" id="show-hours-linear" value="linear" checked="checked"/> Linear</label>
        <label><input type="radio" name="request-hours-scale" id="show-hours-log" value="log"/> Log</label>
      </fieldset>
    </div>
    <p class="muted"><xsl:value-of select="@day"/> · <xsl:value-of select="if (@zone = ('Z', 'UTC', @offset)) then $utc else concat(@zone, ' (', $utc, ')')"/></p>
    <xsl:variable name="day" select="string(@day)"/>
    <xsl:variable name="ticks" select="string-join(for $h in hour return substring($h/@start, 12, 2), ',')"/>
    <xsl:for-each select="('linear', 'log')">
      <bar-chart class="request-hours-{.}" role="img" aria-label="{concat('Requests by hour and class of status on ', $day, if (. = 'log') then ', on a log scale' else '')}" aria-details="request-hours-table"
                 unit="requests" labels="{string-join($labels, ',')}" series="{string-join($series, ',')}" stacks="{$stacks}" scale="{.}" ticks="{$ticks}" links="{$links}" link-action="show only this hour"/>
    </xsl:for-each>
    <details id="request-hours-table">
      <summary>Requests by hour, as a table</summary>
      <div class="table-scroll" tabindex="0" role="group" aria-label="Requests by hour"><sortable-table>
      <table class="basic-table" aria-label="Requests by hour">
        <thead><tr><th>Hour</th><th class="number">Requests</th><xsl:for-each select="reverse($classes)"><th class="number"><xsl:value-of select="."/></th></xsl:for-each></tr></thead>
        <tbody>
          <xsl:for-each select="reverse(hour)">
            <xsl:variable name="hour" select="."/>
            <xsl:variable name="label" select="concat(substring(@start, 1, 10), ' ', substring(@start, 12, 5))"/>
            <tr><td data-sort="{@start}"><xsl:choose>
                <xsl:when test="number(@count) gt 0"><a href="{f:request-url($log, 'hour', string(number(substring(@start, 12, 2))))}" title="Show only the requests in this hour, on any day"><xsl:value-of select="$label"/></a></xsl:when>
                <xsl:otherwise><xsl:value-of select="$label"/></xsl:otherwise>
              </xsl:choose></td><td class="number" data-sort="{@count}"><xsl:value-of select="f:count(@count)"/></td>
              <xsl:for-each select="reverse($classes)">
                <xsl:variable name="n" select="($hour/@*[name() = concat('count-', current())], 0)[1]"/>
                <td class="number" data-sort="{$n}"><xsl:value-of select="f:count($n)"/></td>
              </xsl:for-each>
            </tr>
          </xsl:for-each>
        </tbody>
      </table>
      </sortable-table></div>
    </details>
  </section>
</xsl:template>

<!--
  The User Agents, by group or by string, in one panel: a switch shows one table or the other,
  without script (radio buttons and :has in the CSS); groups first
-->
<xsl:template match="agents" mode="bzadmin-request-counts">
  <xsl:param name="log" as="element(request-log)"/>
  <xsl:variable name="groups" select="../agent-groups"/>
  <section class="panel request-agents" aria-labelledby="request-agents-title">
    <div class="request-clients-header">
      <h3 id="request-agents-title">User Agents</h3>
      <xsl:if test="$groups">
        <fieldset class="request-clients-switch">
          <legend class="visually-hidden">Show the User Agents by</legend>
          <label><input type="radio" name="request-agents" id="show-agent-groups" value="groups" checked="checked"/> Groups</label>
          <label><input type="radio" name="request-agents" id="show-agent-strings" value="strings"/> Strings</label>
        </fieldset>
      </xsl:if>
    </div>
    <xsl:if test="$groups">
      <div class="request-agent-groups">
        <p class="muted">Browsers by name, major version and system, robots and tools by name, others by their first product.</p>
        <xsl:apply-templates select="$groups" mode="bzadmin-request-count-table"><xsl:with-param name="log" select="$log"/></xsl:apply-templates>
      </div>
    </xsl:if>
    <div class="request-agent-strings">
      <xsl:apply-templates select="." mode="bzadmin-request-count-table"><xsl:with-param name="log" select="$log"/></xsl:apply-templates>
    </div>
  </section>
</xsl:template>

<!--
  The clients, by address or by address range, in one panel: a switch shows one table or the other,
  without script (radio buttons and :has in the CSS); addresses first
-->
<xsl:template match="addresses" mode="bzadmin-request-clients">
  <xsl:param name="log" as="element(request-log)"/>
  <xsl:variable name="ranges" select="../ranges"/>
  <section class="panel request-clients" aria-labelledby="request-clients-title">
    <div class="request-clients-header">
      <h3 id="request-clients-title">Clients</h3>
      <xsl:if test="$ranges">
        <fieldset class="request-clients-switch">
          <legend class="visually-hidden">Group the clients by</legend>
          <label><input type="radio" name="request-clients" id="show-client-addresses" value="addresses" checked="checked"/> Addresses</label>
          <label><input type="radio" name="request-clients" id="show-client-ranges" value="ranges"/> Ranges</label>
        </fieldset>
      </xsl:if>
    </div>
    <div class="request-client-addresses">
      <xsl:apply-templates select="." mode="bzadmin-request-count-table"><xsl:with-param name="log" select="$log"/></xsl:apply-templates>
    </div>
    <xsl:if test="$ranges">
      <div class="request-client-ranges">
        <p class="muted">IPv4 addresses by <code>/24</code>, IPv6 by <code>/48</code>.</p>
        <xsl:apply-templates select="$ranges" mode="bzadmin-request-count-table"><xsl:with-param name="log" select="$log"/></xsl:apply-templates>
      </div>
    </xsl:if>
    <xsl:if test="@proxy">
      <p class="muted">Most requests come from <code><xsl:value-of select="@proxy"/></code>, an internal address. If it is a proxy's, the container must apply the forwarded headers before it logs requests: Jetty's <code>ForwardedRequestCustomizer</code> (the <code>http-forwarded</code> module), or Tomcat's <code>RemoteIpValve</code> with <code>requestAttributesEnabled="true"</code> on the <code>AccessLogValve</code>.
        The <a href="{f:to-path('/bzadmin/application')}?view=security">Security view</a> checks this for admin requests.</p>
    </xsl:if>
  </section>
</xsl:template>

<!--
  The paths, by path or by directory, in one panel: a switch shows one table or the other, without
  script (radio buttons and :has in the CSS); paths first
-->
<xsl:template match="paths" mode="bzadmin-request-paths">
  <xsl:param name="log" as="element(request-log)"/>
  <xsl:variable name="directories" select="../directories"/>
  <section class="panel request-paths" aria-labelledby="request-paths-title">
    <div class="request-clients-header">
      <h3 id="request-paths-title">Paths</h3>
      <xsl:if test="$directories">
        <fieldset class="request-clients-switch">
          <legend class="visually-hidden">Group the paths by</legend>
          <label><input type="radio" name="request-paths" id="show-path-paths" value="paths" checked="checked"/> Paths</label>
          <label><input type="radio" name="request-paths" id="show-path-directories" value="directories"/> Directories</label>
        </fieldset>
      </xsl:if>
    </div>
    <div class="request-path-paths">
      <p class="muted">Paths as logged, without their query.</p>
      <xsl:apply-templates select="." mode="bzadmin-request-count-table"><xsl:with-param name="log" select="$log"/></xsl:apply-templates>
    </div>
    <xsl:if test="$directories">
      <div class="request-path-directories">
        <p class="muted">Paths by their first segment; <code>/</code> counts the paths at the root.</p>
        <xsl:apply-templates select="$directories" mode="bzadmin-request-count-table"><xsl:with-param name="log" select="$log"/></xsl:apply-templates>
      </div>
    </xsl:if>
  </section>
</xsl:template>

<!--
  The referrers, by host or as logged, in one panel: a switch shows one table or the other, without
  script (radio buttons and :has in the CSS); hosts first. Only the lines in the extended format have one.
-->
<xsl:template match="referers" mode="bzadmin-request-referers">
  <xsl:param name="log" as="element(request-log)"/>
  <xsl:variable name="hosts" select="../referer-hosts"/>
  <section class="panel request-referers" aria-labelledby="request-referers-title">
    <div class="request-clients-header">
      <h3 id="request-referers-title">Referrers</h3>
      <xsl:if test="$hosts">
        <fieldset class="request-clients-switch">
          <legend class="visually-hidden">Show the referrers by</legend>
          <label><input type="radio" name="request-referers" id="show-referer-hosts" value="hosts" checked="checked"/> Hosts</label>
          <label><input type="radio" name="request-referers" id="show-referer-urls" value="urls"/> URLs</label>
        </fieldset>
      </xsl:if>
    </div>
    <xsl:if test="$hosts">
      <div class="request-referer-hosts">
        <p class="muted">The host of the page that linked to the request, including this site's own pages.</p>
        <xsl:apply-templates select="$hosts" mode="bzadmin-request-count-table"><xsl:with-param name="log" select="$log"/></xsl:apply-templates>
      </div>
    </xsl:if>
    <div class="request-referer-urls">
      <p class="muted">Referrers as logged, with their query.</p>
      <xsl:apply-templates select="." mode="bzadmin-request-count-table"><xsl:with-param name="log" select="$log"/></xsl:apply-templates>
    </div>
  </section>
</xsl:template>

<!--
  The table of the requests by address range, address, User Agent, group of User Agent, path, directory, method,
  referrer or host of the referrer, with its notes.
  The first 10 values are shown, the others returned by the generator (up to 100, 50 ranges) only when
  the switch under the table is on, without script (:has in the CSS); the Other row of each
  state counts what it does not show, so that the shares add up.
-->
<xsl:template match="ranges|addresses|agents|agent-groups|paths|directories|methods|referers|referer-hosts" mode="bzadmin-request-count-table">
  <xsl:param name="log" as="element(request-log)"/>
  <xsl:variable name="kind" select="local-name()"/>
  <xsl:variable name="values" select="range|address|agent|agent-group|path|directory|method|referer|referer-host"/>
  <xsl:variable name="shown" select="10" as="xs:integer"/>
  <xsl:variable name="more" select="$values[position() gt $shown]"/>
  <xsl:variable name="title" select="if ($kind = 'ranges') then 'Client ranges' else if ($kind = 'addresses') then 'Client addresses' else if ($kind = 'agent-groups') then 'User Agent groups' else if ($kind = 'paths') then 'Paths' else if ($kind = 'directories') then 'Directories' else if ($kind = 'methods') then 'Methods' else if ($kind = 'referers') then 'Referrers' else if ($kind = 'referer-hosts') then 'Referrer hosts' else 'User Agents'"/>
  <xsl:variable name="column" select="if ($kind = 'ranges') then 'Range' else if ($kind = 'addresses') then 'Address' else if ($kind = 'agent-groups') then 'Group' else if ($kind = 'paths') then 'Path' else if ($kind = 'directories') then 'Directory' else if ($kind = 'methods') then 'Method' else if ($kind = 'referers') then 'Referrer' else if ($kind = 'referer-hosts') then 'Host' else 'User Agent'"/>
    <div class="request-count-list">
    <div class="table-scroll" tabindex="0" role="group" aria-label="{$title}"><sortable-table>
    <table class="basic-table request-counts-table" aria-label="{concat('Requests by ', lower-case($column))}">
      <thead><tr><th><xsl:value-of select="$column"/></th><th class="number">Requests</th><th class="number">Share</th></tr></thead>
      <tbody>
        <xsl:for-each select="$values">
          <xsl:variable name="value" select="string((@cidr, @ip, @name, @host, text())[1])"/>
          <!-- A User Agent cut at its limit is matched by its start, within the limit of the filter; a path
               cut at its limit by its start and '*', and a directory by the paths in it -->
          <xsl:variable name="filter" select="if ($kind = 'agents') then substring(replace($value, '…$', ''), 1, 256)
              else if ($kind = 'directories' or ($kind = ('paths', 'referers') and ends-with($value, '…'))) then concat(replace($value, '…$', ''), '*')
              else $value"/>
          <tr>
            <!-- Internal addresses and ranges muted -->
            <xsl:variable name="class" select="string-join((if (position() gt $shown) then 'request-more' else (), if (@scope) then 'request-internal' else ()), ' ')"/>
            <xsl:if test="$class != ''"><xsl:attribute name="class" select="$class"/></xsl:if>
            <td class="request-value">
              <xsl:choose>
                <!-- A method or host of the referrer cut at its limit: no filter matches it by its start -->
                <xsl:when test="$kind = ('methods', 'referer-hosts') and ends-with($value, '…')"><xsl:value-of select="$value"/></xsl:when>
                <!-- '-' too: the request lines without a method -->
                <xsl:when test="$kind = 'methods'"><a href="{f:request-url($log, 'method', $value)}" title="Show only these requests"><xsl:value-of select="if ($value = '-') then '- (none)' else $value"/></a></xsl:when>
                <!-- '-' too: the requests without a referrer -->
                <xsl:when test="$kind = ('referers', 'referer-hosts')"><a href="{f:request-url($log, if ($kind = 'referers') then 'referer' else 'referer-host', $filter)}" title="Show only these requests"><xsl:value-of select="if ($value = '-') then '- (none)' else $value"/></a></xsl:when>
                <xsl:when test="$kind = ('paths', 'directories')">
                  <!-- No filter selects the paths at the root only -->
                  <xsl:choose>
                    <xsl:when test="$kind = 'directories' and $value = '/'"><xsl:value-of select="$value"/></xsl:when>
                    <xsl:otherwise><a href="{f:request-url($log, 'path', $filter)}" title="Show only these requests"><xsl:value-of select="$value"/></a></xsl:otherwise>
                  </xsl:choose>
                </xsl:when>
                <xsl:when test="$value = '-' or ($kind = 'addresses' and not(matches($value, '^[0-9a-fA-F:.\[\]]+$')))"><xsl:value-of select="if ($value = '-') then '- (none)' else $value"/></xsl:when>
                <xsl:otherwise><a href="{f:request-url($log, if ($kind = 'agents') then 'agent' else if ($kind = 'agent-groups') then 'agent-group' else 'ip', $filter)}" title="Show only these requests"><xsl:value-of select="$value"/></a></xsl:otherwise>
              </xsl:choose>
              <xsl:if test="@kind = ('bot', 'tool')"><xsl:text> </xsl:text><span class="tag"><xsl:value-of select="@kind"/></span></xsl:if>
              <xsl:if test="@scope"><xsl:text> </xsl:text><span class="tag request-scope"><xsl:value-of select="@scope"/></span></xsl:if>
              <xsl:if test="@self = 'true'"><xsl:text> </xsl:text><span class="tag" title="The address of this browser">you</span></xsl:if>
              <!-- To look the address up elsewhere -->
              <xsl:if test="$kind = 'addresses' and matches($value, '^[0-9a-fA-F:.\[\]]+$')">
                <xsl:text> </xsl:text><button type="button" class="link-button request-copy" title="Copy the address"><svg-icon name="copy"/><span class="visually-hidden">Copy <xsl:value-of select="$value"/></span></button>
              </xsl:if>
              <!-- To test the path: the script copies its URL on this host; not a path cut at its limit -->
              <xsl:if test="$kind = 'paths' and starts-with($value, '/') and not(ends-with($value, '…'))">
                <xsl:text> </xsl:text><button type="button" class="link-button request-copy" data-copy="url" title="Copy the URL"><svg-icon name="copy"/><span class="visually-hidden">Copy the URL of <xsl:value-of select="$value"/></span></button>
              </xsl:if>
            </td>
            <td class="number" data-sort="{@count}"><xsl:value-of select="f:count(@count)"/></td>
            <td class="number" data-sort="{@count}"><xsl:value-of select="f:request-share(@count, $log)"/></td>
          </tr>
        </xsl:for-each>
        <xsl:choose>
          <xsl:when test="$more">
            <!-- Other while the values after the first are hidden; values unknown after an overflow -->
            <xsl:call-template name="bzadmin-request-other">
              <xsl:with-param name="log" select="$log"/>
              <xsl:with-param name="class" select="'request-other request-other-shown'"/>
              <xsl:with-param name="count" select="sum(for $c in ($more/@count, other/@count) return xs:integer($c))"/>
              <xsl:with-param name="values" select="if (other and not(other/@values)) then () else count($more) + sum(for $v in other/@values return xs:integer($v))"/>
            </xsl:call-template>
            <xsl:for-each select="other">
              <xsl:call-template name="bzadmin-request-other">
                <xsl:with-param name="log" select="$log"/>
                <xsl:with-param name="class" select="'request-other request-other-all'"/>
                <xsl:with-param name="count" select="@count"/>
                <xsl:with-param name="values" select="@values"/>
              </xsl:call-template>
            </xsl:for-each>
          </xsl:when>
          <xsl:otherwise>
            <xsl:for-each select="other">
              <xsl:call-template name="bzadmin-request-other">
                <xsl:with-param name="log" select="$log"/>
                <xsl:with-param name="class" select="'request-other'"/>
                <xsl:with-param name="count" select="@count"/>
                <xsl:with-param name="values" select="@values"/>
              </xsl:call-template>
            </xsl:for-each>
          </xsl:otherwise>
        </xsl:choose>
      </tbody>
    </table>
    </sortable-table></div>
    <xsl:if test="$more">
      <p class="request-more-toggle"><label><input type="checkbox" role="switch"/> Show the top <xsl:value-of select="f:count(count($values))"/></label></p>
    </xsl:if>
    </div>
    <xsl:if test="number(@not-path) gt 0">
      <p class="muted"><xsl:value-of select="f:count(@not-path)"/> requests for targets that are not paths, such as <code>*</code> or a full URL, are not in a directory.</p>
    </xsl:if>
    <xsl:if test="number(@not-url) gt 0">
      <p class="muted"><xsl:value-of select="f:count(@not-url)"/> requests with a referrer that is not a URL, such as a name or a path, are not counted by host.</p>
    </xsl:if>
    <xsl:if test="number(@empty) gt 0">
      <p class="muted"><xsl:value-of select="f:count(@empty)"/> requests with an empty referrer are not counted by host; those without one are counted as <code>-</code>.</p>
    </xsl:if>
    <xsl:if test="number(@not-ip) gt 0">
      <p class="muted"><xsl:value-of select="f:count(@not-ip)"/> requests from clients logged by name, not address, are not in a range.</p>
    </xsl:if>
    <xsl:if test="@overflow = 'true'">
      <p class="muted">Too many different values to count each of them: the counts of the values shown may be low, and the others are counted together.</p>
    </xsl:if>
</xsl:template>

<!--
  The row of the requests not shown in a table of counts: their count, share and number of values when known
-->
<xsl:template name="bzadmin-request-other">
  <xsl:param name="log" as="element(request-log)"/>
  <xsl:param name="class" as="xs:string"/>
  <xsl:param name="count"/>
  <xsl:param name="values"/>
  <tr class="{$class}">
    <td data-sort="">Other<xsl:if test="exists($values)"> (<xsl:value-of select="f:count($values)"/><xsl:value-of select="if (number($values) = 1) then ' value' else ' values'"/>)</xsl:if></td>
    <td class="number" data-sort="{$count}"><xsl:value-of select="f:count($count)"/></td>
    <td class="number" data-sort="{$count}"><xsl:value-of select="f:request-share($count, $log)"/></td>
  </tr>
</xsl:template>

<!--
  The most recent requests that match, most recent first, with their referrer and User Agent as
  columns that a switch shows (by CSS, without script)
-->
<xsl:template match="rows" mode="bzadmin-request-rows">
  <xsl:param name="log" as="element(request-log)"/>
  <section class="panel request-rows" aria-labelledby="request-rows-title">
    <h3 id="request-rows-title">Most recent requests</h3>
    <p class="muted">
      <xsl:choose>
        <xsl:when test="number(@kept) lt number($log/@matched)">The last <xsl:value-of select="f:count(@kept)"/> of the <xsl:value-of select="f:count($log/@matched)"/> requests that match<xsl:if test="number(@dropped) gt 0">: fewer than <xsl:value-of select="f:count(@requested)"/>, to keep the page within its size</xsl:if>.</xsl:when>
        <xsl:otherwise>The <xsl:value-of select="f:count(@kept)"/><xsl:value-of select="if (@kept = '1') then ' request' else ' requests'"/> that match.</xsl:otherwise>
      </xsl:choose>
      <xsl:text> Bytes are as logged by the server: Jetty's default format includes the response headers, while Tomcat's and Apache's usual formats count the body only.</xsl:text></p>
    <p class="request-details-toggle"><label><input type="checkbox" role="switch" id="show-request-details"/> Show the referrer and User Agent</label></p>
    <div class="table-scroll" tabindex="0" role="group" aria-label="Most recent requests"><sortable-table>
    <table class="basic-table request-rows-table" aria-label="Most recent requests">
      <thead>
        <tr>
          <th class="time">Time</th>
          <th>Client</th>
          <th>Request</th>
          <th class="number">Status</th>
          <th class="number">Bytes</th>
          <th class="request-detail">Referrer</th>
          <th class="request-detail">User Agent</th>
        </tr>
      </thead>
      <tbody>
        <xsl:for-each select="reverse(row)">
          <tr>
            <xsl:if test="@agent"><xsl:attribute name="title" select="concat('Referrer: ', @referer, '&#xA;User Agent: ', @agent)"/></xsl:if>
            <td><xsl:choose>
              <xsl:when test="@time"><time datetime="{@time}"><xsl:value-of select="f:request-time(@time)"/></time></xsl:when>
              <xsl:otherwise>—</xsl:otherwise>
            </xsl:choose></td>
            <td class="request-client"><xsl:if test="@scope"><xsl:attribute name="class" select="'request-client muted'"/><xsl:attribute name="title" select="concat(@scope, ' address')"/></xsl:if><xsl:value-of select="@ip"/><xsl:if test="@user != '-'"><span class="muted"> (<xsl:value-of select="@user"/>)</span></xsl:if></td>
            <td class="request-value"><xsl:if test="@method"><b><xsl:value-of select="@method"/></b><xsl:text> </xsl:text></xsl:if><xsl:choose>
              <xsl:when test="contains(@target, '?')"><xsl:value-of select="substring-before(@target, '?')"/><span class="muted">?<xsl:value-of select="substring-after(@target, '?')"/></span></xsl:when>
              <xsl:otherwise><xsl:value-of select="@target"/></xsl:otherwise>
            </xsl:choose></td>
            <td class="number" data-sort="{@status}"><span class="tag request-status slot-{f:status-slot(@status)}"><xsl:value-of select="@status"/></span></td>
            <td class="number" data-sort="{(@bytes, -1)[1]}"><xsl:value-of select="if (@bytes) then f:count(@bytes) else '—'"/></td>
            <td class="request-detail request-value"><xsl:value-of select="@referer"/></td>
            <td class="request-detail request-value"><xsl:value-of select="@agent"/></td>
          </tr>
        </xsl:for-each>
      </tbody>
    </table>
    </sortable-table></div>
  </section>
</xsl:template>

<!--
  The Trends view (beta): a form to select a daily request log and days of its last 14, and
  the summaries of the days selected in #request-trend, from GetRequestTrends: the requests every
  5 minutes and the active clients by hour, of one day or, for several days, of each day and their
  average, and a table by hour.
-->
<xsl:template match="content[@name='logs-trends']" mode="bzadmin-content">
  <xsl:variable name="trends" select="request-trends"/>
  <div id="request-trend-view">
    <section class="panel">
      <xsl:choose>
        <xsl:when test="$trends/@log">
          <xsl:apply-templates select="$trends" mode="bzadmin-trend-form"/>
        </xsl:when>
        <xsl:otherwise>
          <p>No daily request log: the Trends view shows request logs with a date in their name, such as <code>2026_12_23.request.log</code>. The <a href="{f:to-path('/bzadmin/logs/requests')}">Requests view</a> analyses any log file.</p>
        </xsl:otherwise>
      </xsl:choose>
    </section>
    <section id="request-trend">
      <xsl:apply-templates select="$trends/no-log" mode="bzadmin-request-log"/>
      <xsl:if test="$trends/request-trend">
        <xsl:call-template name="bzadmin-trend-view">
          <xsl:with-param name="trends" select="$trends/request-trend"/>
        </xsl:call-template>
      </xsl:if>
    </section>
  </div>
</xsl:template>

<!--
  The page of the summary of one file ('bzadmin-logs-trends-file'), from GetRequestTrend: the view
  of its day, without a form
-->
<xsl:template match="content[@name='logs-trend']" mode="bzadmin-content">
  <div id="request-trend-view">
    <section id="request-trend">
      <xsl:apply-templates select="no-log[not(@reason = 'no-file')]" mode="bzadmin-request-log"/>
      <xsl:if test="request-trend">
        <xsl:call-template name="bzadmin-trend-view">
          <xsl:with-param name="trends" select="request-trend"/>
        </xsl:call-template>
      </xsl:if>
    </section>
  </div>
</xsl:template>

<!--
  The form of the Trends view: the request log, when there are several, and a button for each of
  the last 14 days, a checkbox, those without a file disabled, with the size
  of its file below, on disk for an archive ('gz'). The script shows the days at once when one is
  checked; without it, the button "Show" does.
-->
<xsl:template match="request-trends" mode="bzadmin-trend-form">
  <form id="trend-form" class="trend-form" action="{f:to-path('/bzadmin/logs/trends')}">
    <div class="trend-form-header">
      <xsl:choose>
        <xsl:when test="count(series) gt 1">
          <label for="trend-log">Request log</label>
          <select id="trend-log" name="log">
            <xsl:for-each select="series">
              <option value="{@key}"><xsl:if test="@selected"><xsl:attribute name="selected">selected</xsl:attribute></xsl:if><xsl:value-of select="@key"/></option>
            </xsl:for-each>
          </select>
        </xsl:when>
        <xsl:otherwise>
          <span class="trend-log">Request log <code><xsl:value-of select="@log"/></code></span>
          <input type="hidden" name="log" value="{@log}"/>
        </xsl:otherwise>
      </xsl:choose>
      <button type="button" class="info-button link-button" popovertarget="trend-about" aria-label="About trends"><svg-icon name="info-circle"/></button>
      <div id="trend-about" class="info-popover" popover="">
        <p>The requests of a daily request log every 5 minutes, and its active clients by hour, from midnight in the time zone of the server. Select several days to compare them with their average. A summary of each file is kept in memory while the file is unchanged, so that showing it again does not read it. The log being written is read again at most once a minute: the requests of the last minute may not be shown yet.</p>
        <p>This view is a beta.</p>
      </div>
    </div>
    <fieldset class="trend-days">
      <legend class="visually-hidden">Days to show</legend>
      <xsl:for-each select="day">
        <div class="trend-day-item">
          <label class="trend-day">
            <input type="checkbox" name="day" value="{@date}">
              <xsl:if test="@size"><xsl:attribute name="aria-describedby" select="concat('trend-size-', @date)"/></xsl:if>
              <xsl:if test="@selected"><xsl:attribute name="checked">checked</xsl:attribute></xsl:if>
              <xsl:if test="not(@id)"><xsl:attribute name="disabled">disabled</xsl:attribute></xsl:if>
            </input>
            <span class="trend-day-week"><xsl:value-of select="format-date(xs:date(@date), '[FNn,3-3]')"/></span>
            <xsl:text> </xsl:text>
            <span class="trend-day-date"><xsl:value-of select="format-date(xs:date(@date), '[D] [MNn,3-3]')"/></span>
            <xsl:if test="not(@id)"><span class="visually-hidden"> (no file)</span></xsl:if>
          </label>
          <xsl:if test="@size">
            <span class="trend-day-size" id="trend-size-{@date}"><xsl:if test="@compressed = 'true'"><xsl:attribute name="title">Compressed archive: its size on disk</xsl:attribute></xsl:if><xsl:value-of select="f:size(@size)"/><xsl:if test="@compressed = 'true'"> gz</xsl:if></span>
          </xsl:if>
        </div>
      </xsl:for-each>
    </fieldset>
    <p class="trend-form-actions"><button type="submit" id="trend-submit" class="button">Show<span class="visually-hidden"> the days selected</span></button></p>
  </form>
</xsl:template>

<!-- A day, as on the buttons of the form: 'Wed 23 Dec' -->
<xsl:function name="f:trend-day-name" as="xs:string">
  <xsl:param name="date" as="xs:string"/>
  <xsl:sequence select="if ($date castable as xs:date) then format-date(xs:date($date), '[FNn,3-3] [D] [MNn,3-3]') else $date"/>
</xsl:function>

<!--
  The day that a summary shows, in the time zone of the server, as the chart by hour of the Requests
  view: the date in the name of the file (such as 2026_12_09.request.log) when the file has requests
  on that day or none at all, otherwise the day of the last request
-->
<xsl:function name="f:trend-date" as="xs:string?">
  <xsl:param name="trend" as="element(request-trend)"/>
  <xsl:variable name="days" select="$trend/buckets/bucket/substring(@start, 1, 10)"/>
  <xsl:variable name="pattern" select="'^.*?\D((19|20)\d{2})[-_](0[1-9]|1[0-2])[-_](0[1-9]|[12]\d|3[01])\D.*$'"/>
  <xsl:variable name="name" select="concat(' ', $trend/@name, ' ')"/>
  <xsl:variable name="named" select="if (matches($name, $pattern)) then replace($name, $pattern, '$1-$3-$4') else ''"/>
  <xsl:sequence select="if ($named != '' and ($named = $days or empty($days))) then $named else $days[last()]"/>
</xsl:function>

<!-- The minute of the day of a bucket or an hour, from its local time -->
<xsl:function name="f:trend-minute" as="xs:integer">
  <xsl:param name="start" as="attribute(start)"/>
  <xsl:sequence select="xs:integer(substring($start, 12, 2)) * 60 + xs:integer(substring($start, 15, 2))"/>
</xsl:function>

<!-- The values of a slot, added up from buckets -->
<xsl:variable name="trend-fields" select="('count', 'count-2xx', 'count-3xx', 'count-4xx', 'count-5xx', 'bytes', 'robots')"/>

<!--
  The slots of a step in minutes (5 or 60) over the day of a summary, from midnight, by local time:
  288 or 24 of them, whatever the requests. A slot is covered when it is between the first and last
  requests of the file, the day before or after included: the others are unknown, not zero. A covered
  slot without requests is zero. When clocks go back, the repeated hour adds up into one; when they go
  forward, the hour skipped is zero. With a step of 60, each slot has the estimate of its active clients,
  and `whole` when the file covers all of it, within 5 minutes.
-->
<xsl:function name="f:trend-slots" as="element(slot)*">
  <xsl:param name="trend" as="element(request-trend)"/>
  <xsl:param name="step" as="xs:integer"/>
  <xsl:variable name="day" select="f:trend-date($trend)"/>
  <xsl:variable name="all" select="$trend/buckets/bucket[@start castable as xs:dateTime]"/>
  <xsl:variable name="buckets" select="$all[substring(@start, 1, 10) = $day]"/>
  <xsl:variable name="from" select="if (empty($buckets)) then 1440 else if (substring($all[1]/@start, 1, 10) lt $day) then 0 else f:trend-minute($buckets[1]/@start)"/>
  <xsl:variable name="to" select="if (empty($buckets)) then -1 else if (substring($all[last()]/@start, 1, 10) gt $day) then 1435 else f:trend-minute($buckets[last()]/@start)"/>
  <!-- The buckets added up by slot, found by key -->
  <xsl:variable name="sums">
    <xsl:for-each-group select="$buckets" group-by="f:trend-minute(@start) idiv $step">
      <sum key="{current-grouping-key()}">
        <xsl:for-each select="$trend-fields">
          <xsl:variable name="name" select="."/>
          <xsl:attribute name="{$name}" select="sum(current-group()/@*[name() = $name]/xs:integer(.))"/>
        </xsl:for-each>
      </sum>
    </xsl:for-each-group>
  </xsl:variable>
  <xsl:variable name="hours" select="$trend/clients/hour[substring(@start, 1, 10) = $day]"/>
  <xsl:if test="exists($buckets)">
    <xsl:for-each select="0 to 1440 idiv $step - 1">
      <xsl:variable name="key" select="."/>
      <xsl:variable name="minute" select="$key * $step"/>
      <xsl:variable name="time" select="concat(format-number($minute idiv 60, '00'), ':', format-number($minute mod 60, '00'))"/>
      <xsl:variable name="sum" select="key('trend-sum', string($key), $sums)"/>
      <slot key="{$key}" label="{concat($day, ' ', $time)}" time="{$time}" hour="{$minute idiv 60}" day="{$day}">
        <xsl:choose>
          <xsl:when test="$minute + $step gt $from and $minute le $to">
            <xsl:for-each select="$trend-fields">
              <xsl:attribute name="{.}" select="($sum/@*[name() = current()], 0)[1]"/>
            </xsl:for-each>
            <xsl:if test="$step = 60">
              <xsl:attribute name="clients" select="(max($hours[f:trend-minute(@start) idiv 60 = $key]/@estimate/xs:integer(.)), 0)[1]"/>
              <xsl:if test="$minute ge $from - 5 and $minute + 55 le $to + 5"><xsl:attribute name="whole" select="'true'"/></xsl:if>
            </xsl:if>
          </xsl:when>
          <xsl:otherwise><xsl:attribute name="uncovered" select="'true'"/></xsl:otherwise>
        </xsl:choose>
      </slot>
    </xsl:for-each>
  </xsl:if>
</xsl:function>

<xsl:key name="trend-sum" match="sum" use="@key"/>
<xsl:key name="trend-slot" match="slot" use="@key"/>

<!--
  The slots of several days, in a document, so that those of the same time are found by key: a day
  for each summary, with its slots of the step
-->
<xsl:function name="f:trend-days" as="document-node()">
  <xsl:param name="trends" as="element(request-trend)*"/>
  <xsl:param name="step" as="xs:integer"/>
  <xsl:document>
    <xsl:for-each select="$trends">
      <day date="{f:trend-date(.)}" name="{f:trend-day-name(string(f:trend-date(.)))}"><xsl:sequence select="f:trend-slots(., $step)"/></day>
    </xsl:for-each>
  </xsl:document>
</xsl:function>

<!--
  The average of the days at each time: the values of the days that cover it, divided by their
  number, to one decimal (bytes to the byte); `uncovered` when none does. An hour is `whole` when every day that covers
  it covers all of it. The times are those of the first day with slots: a day without requests has none.
-->
<xsl:function name="f:trend-average" as="element(slot)*">
  <xsl:param name="days" as="document-node()"/>
  <xsl:for-each select="($days/day[slot])[1]/slot">
    <xsl:variable name="covered" select="key('trend-slot', @key, $days)[not(@uncovered)]"/>
    <slot key="{@key}" label="{@time}" time="{@time}" hour="{@hour}" days="{count($covered)}">
      <xsl:choose>
        <xsl:when test="exists($covered)">
          <xsl:for-each select="$trend-fields, (if (exists($covered/@clients)) then 'clients' else ())">
            <xsl:variable name="average" select="avg($covered/@*[name() = current()]/xs:decimal(.))"/>
            <xsl:attribute name="{.}" select="if (. = 'bytes') then round($average) else round-half-to-even($average, 1)"/>
          </xsl:for-each>
          <xsl:if test="exists($covered/@clients) and empty($covered[not(@whole)])"><xsl:attribute name="whole" select="'true'"/></xsl:if>
        </xsl:when>
        <xsl:otherwise><xsl:attribute name="uncovered" select="'true'"/></xsl:otherwise>
      </xsl:choose>
    </slot>
  </xsl:for-each>
</xsl:function>

<!-- The ticks under a chart of the day: every hour by hour, every 3 hours by 5 minutes -->
<xsl:function name="f:trend-ticks" as="xs:string">
  <xsl:param name="slots" as="element(slot)*"/>
  <xsl:param name="step" as="xs:integer"/>
  <xsl:variable name="every" select="if ($step = 60) then 1 else 3"/>
  <xsl:sequence select="string-join(for $s in $slots return
      if (ends-with($s/@time, ':00') and xs:integer($s/@hour) mod $every = 0) then substring($s/@time, 1, 2) else '', ',')"/>
</xsl:function>

<!-- A value of a slot for a chart: empty where the file says nothing -->
<xsl:function name="f:trend-value" as="xs:string">
  <xsl:param name="slot" as="element(slot)?"/>
  <xsl:param name="field" as="xs:string"/>
  <xsl:sequence select="if (empty($slot) or $slot/@uncovered) then '' else string($slot/@*[name() = $field])"/>
</xsl:function>

<!-- An average, to one decimal at most: '1,203' or '2.5' -->
<xsl:function name="f:trend-number" as="xs:string">
  <xsl:param name="value"/>
  <xsl:sequence select="format-number(number($value), '#,##0.#')"/>
</xsl:function>

<!--
  The view of the summaries of one day or more: what was read, the key metrics, the requests every 5
  minutes, the active clients by hour and the table by hour; for several days, the line of each day
  and their average.
-->
<xsl:template name="bzadmin-trend-view">
  <xsl:param name="trends" as="element(request-trend)+"/>
  <xsl:variable name="several" select="count($trends) gt 1"/>
  <xsl:variable name="days5" select="f:trend-days($trends, 5)"/>
  <xsl:variable name="days60" select="f:trend-days($trends, 60)"/>
  <xsl:variable name="average5" select="if ($several) then f:trend-average($days5) else ()"/>
  <xsl:variable name="average60" select="if ($several) then f:trend-average($days60) else ()"/>
  <xsl:variable name="first" select="$trends[1]"/>
  <xsl:choose>
    <xsl:when test="$several">
      <h2>Trends: <xsl:value-of select="count($trends)"/> days <span class="tag">Beta</span></h2>
    </xsl:when>
    <xsl:otherwise>
      <h2>Trends: <a href="{f:to-path('/bzadmin/logs/raw')}?id={$first/@id}"><i><xsl:value-of select="$first/@name"/></i></a><xsl:text> </xsl:text><span class="tag">Beta</span></h2>
    </xsl:otherwise>
  </xsl:choose>
  <xsl:call-template name="bzadmin-trend-metrics">
    <xsl:with-param name="days" select="$days60"/>
    <xsl:with-param name="average" select="$average60"/>
    <xsl:with-param name="trends" select="$trends"/>
  </xsl:call-template>
  <xsl:for-each select="$trends">
    <xsl:variable name="i" select="position()"/>
    <xsl:apply-templates select="." mode="bzadmin-trend-coverage">
      <xsl:with-param name="hours" select="$days60/day[$i]/slot"/>
      <xsl:with-param name="several" select="$several"/>
    </xsl:apply-templates>
  </xsl:for-each>
  <xsl:call-template name="bzadmin-trend-missing">
    <xsl:with-param name="trends" select="$trends[@recognized != '0']"/>
  </xsl:call-template>
  <xsl:if test="$days60/day/slot">
    <xsl:variable name="period">
      <xsl:apply-templates select="$first" mode="bzadmin-trend-period"><xsl:with-param name="days" select="$days60/day"/></xsl:apply-templates>
    </xsl:variable>
    <xsl:variable name="legend">
      <xsl:if test="$several">
        <p class="trend-legend"><span class="trend-legend-item"><span class="trend-swatch trend-swatch-day"/>Each day</span><span class="trend-legend-item"><span class="trend-swatch trend-swatch-average"/>Average of <xsl:value-of select="count($trends)"/> days</span></p>
      </xsl:if>
    </xsl:variable>
    <section class="panel trend-requests" aria-labelledby="trend-requests-title">
      <div class="request-clients-header">
        <h3 id="trend-requests-title">Requests per hour, by <span id="trend-requests-interval">5</span> minutes</h3>
        <div class="trend-switches">
          <fieldset class="request-clients-switch">
            <legend class="visually-hidden">Show the requests</legend>
            <xsl:for-each select="'total', '2xx', '3xx', '4xx', '5xx'">
              <label><input type="radio" name="trend-requests-measure" id="show-trend-{.}" value="{.}">
                <xsl:if test=". = 'total'"><xsl:attribute name="checked">checked</xsl:attribute></xsl:if>
              </input><xsl:text> </xsl:text><xsl:value-of select="if (. = 'total') then 'Total' else ."/></label>
            </xsl:for-each>
          </fieldset>
          <!-- Shown by the script, which adds up the slots of 5 minutes in the page -->
          <fieldset class="request-clients-switch trend-interval-switch" hidden="hidden">
            <legend class="visually-hidden">Interval</legend>
            <xsl:for-each select="5, 10, 15, 20, 30">
              <label><input type="radio" name="trend-requests-interval" value="{.}">
                <xsl:if test=". = 5"><xsl:attribute name="checked">checked</xsl:attribute></xsl:if>
              </input><xsl:text> </xsl:text><xsl:value-of select="."/> min</label>
            </xsl:for-each>
          </fieldset>
        </div>
      </div>
      <xsl:sequence select="$period"/>
      <xsl:for-each select="'total', '2xx', '3xx', '4xx', '5xx'">
        <xsl:call-template name="bzadmin-trend-chart">
          <xsl:with-param name="class" select="concat('trend-chart trend-requests-', .)"/>
          <xsl:with-param name="label" select="if (. = 'total') then 'Requests per hour, by 5 minutes' else concat('Requests with status ', ., ' per hour, by 5 minutes')"/>
          <xsl:with-param name="field" select="if (. = 'total') then 'count' else concat('count-', .)"/>
          <xsl:with-param name="unit" select="'requests'"/>
          <xsl:with-param name="days" select="$days5"/>
          <xsl:with-param name="average" select="$average5"/>
          <xsl:with-param name="step" select="5"/>
          <xsl:with-param name="interval" select="5"/>
        </xsl:call-template>
      </xsl:for-each>
      <xsl:sequence select="$legend"/>
    </section>
    <section class="panel trend-clients" aria-labelledby="trend-clients-title">
      <div class="request-clients-header">
        <h3 id="trend-clients-title">Active clients by hour <button type="button" class="info-button link-button" popovertarget="trend-clients-about" aria-label="About active clients"><svg-icon name="info-circle"/></button></h3>
        <div id="trend-clients-about" class="info-popover" popover="">
          <p>The distinct pairs of address and User Agent that made a request in the hour, robots and tools excluded, estimated within about 3%.</p>
          <p>They are not people: those who share an address and a browser count once, and a device whose address changes counts more than once. The numbers of different hours cannot be added.</p>
        </div>
      </div>
      <xsl:choose>
        <xsl:when test="$trends/@proxy">
          <p class="warning callout">Most requests come from <code><xsl:value-of select="($trends/@proxy)[1]"/></code>, an internal address: the clients cannot be told apart. If it is a proxy's, the container must apply the forwarded headers before it logs requests: Jetty's <code>ForwardedRequestCustomizer</code> (the <code>http-forwarded</code> module), or Tomcat's <code>RemoteIpValve</code> with <code>requestAttributesEnabled="true"</code> on the <code>AccessLogValve</code>.</p>
        </xsl:when>
        <xsl:otherwise>
          <xsl:sequence select="$period"/>
          <xsl:call-template name="bzadmin-trend-chart">
            <xsl:with-param name="class" select="'trend-chart trend-clients-chart'"/>
            <xsl:with-param name="label" select="'Active clients by hour, estimated'"/>
            <xsl:with-param name="field" select="'clients'"/>
            <xsl:with-param name="unit" select="'clients'"/>
            <xsl:with-param name="days" select="$days60"/>
            <xsl:with-param name="average" select="$average60"/>
            <xsl:with-param name="step" select="60"/>
          </xsl:call-template>
          <xsl:sequence select="$legend"/>
        </xsl:otherwise>
      </xsl:choose>
    </section>
    <xsl:call-template name="bzadmin-trend-hours">
      <xsl:with-param name="trend" select="if ($several) then () else $first"/>
      <xsl:with-param name="hours" select="if ($several) then $average60 else $days60/day/slot"/>
      <xsl:with-param name="proxy" select="exists($trends/@proxy)"/>
      <xsl:with-param name="days" select="count($trends)"/>
    </xsl:call-template>
  </xsl:if>
  <xsl:if test="not($several)">
    <p class="muted">The <a href="{f:to-path('/bzadmin/logs/requests')}?id={$first/@id}">Requests view</a> analyses the requests of this file in detail, with filters.</p>
  </xsl:if>
</xsl:template>

<!--
  A line chart of the day, a value of the slots of a step: for one day, its line; for several, the
  line of each day and, emphasized, their average. Labels are the times, with the date for one day.
  Each day has a value in every slot, empty where it has none, so that the lines keep their names.
-->
<xsl:template name="bzadmin-trend-chart">
  <xsl:param name="class" as="xs:string"/>
  <xsl:param name="label" as="xs:string"/>
  <xsl:param name="field" as="xs:string"/>
  <xsl:param name="unit" as="xs:string"/>
  <xsl:param name="days" as="document-node()"/>
  <xsl:param name="average" as="element(slot)*"/>
  <xsl:param name="step" as="xs:integer"/>
  <!-- The minutes of a slot of requests, drawn as their rate an hour -->
  <xsl:param name="interval" as="xs:integer?"/>
  <xsl:variable name="slots" select="($days/day[slot])[1]/slot"/>
  <xsl:choose>
    <xsl:when test="count($days/day) gt 1">
      <xsl:variable name="names" select="($days/day/@name, 'Average')"/>
      <bar-chart class="{$class}" type="line" role="img" aria-label="{$label}, {count($days/day)} days and their average" aria-details="trend-hours-table" unit="{$unit}"
                 labels="{string-join($slots/@time, ',')}" series="{string-join($names, ',')}" emphasis="Average"
                 stacks="{string-join(for $a in $average return string-join((for $d in $days/day return f:trend-value(key('trend-slot', $a/@key, $d), $field), f:trend-value($a, $field)), ','), ';')}"
                 ticks="{f:trend-ticks($slots, $step)}">
        <xsl:if test="exists($interval)"><xsl:attribute name="interval" select="$interval"/></xsl:if>
      </bar-chart>
    </xsl:when>
    <xsl:otherwise>
      <bar-chart class="{$class}" type="line" role="img" aria-label="{$label}" aria-details="trend-hours-table" unit="{$unit}"
                 labels="{string-join($slots/@label, ',')}" values="{string-join(for $s in $slots return f:trend-value($s, $field), ',')}"
                 ticks="{f:trend-ticks($slots, $step)}">
        <xsl:if test="exists($interval)"><xsl:attribute name="interval" select="$interval"/></xsl:if>
      </bar-chart>
    </xsl:otherwise>
  </xsl:choose>
</xsl:template>

<!--
  The four key metrics: requests, with the share of robots and tools, server errors, and the busiest and
  quietest hours, the busiest with its active clients. For several days, the requests of a day are the
  average of the days that the files cover whole, or of all days when none is; the busiest and quietest
  hours are those of the average day, the busiest with the most requests in that hour on any day.
-->
<xsl:template name="bzadmin-trend-metrics">
  <xsl:param name="days" as="document-node()"/>
  <xsl:param name="average" as="element(slot)*"/>
  <xsl:param name="trends" as="element(request-trend)+"/>
  <xsl:variable name="several" select="count($trends) gt 1"/>
  <xsl:variable name="hours" select="$days/day/slot"/>
  <xsl:variable name="total" select="sum($hours/@count/xs:integer(.))"/>
  <xsl:variable name="errors" select="sum($hours/@count-5xx/xs:integer(.))"/>
  <xsl:variable name="robots" select="sum($hours/@robots/xs:integer(.))"/>
  <xsl:variable name="complete" select="$days/day[slot][empty(slot[not(@whole)])]"/>
  <xsl:variable name="counted" select="if (exists($complete)) then $complete else $days/day"/>
  <xsl:variable name="day-hours" select="(if ($several) then $average else $hours)[not(@uncovered)]"/>
  <xsl:variable name="whole" select="$day-hours[@whole]"/>
  <xsl:variable name="quietest" select="$whole[number(@count) = min($whole/@count/number(.))][1]"/>
  <xsl:variable name="busiest" select="$day-hours[number(@count) = max($day-hours/@count/number(.))][1]"/>
  <xsl:variable name="highest" select="$hours[not(@uncovered)][number(@count) = max($hours[not(@uncovered)]/@count/number(.))][1]"/>
  <xsl:variable name="clients" select="if ($trends/@proxy or not(number($busiest/@clients) ge 0.5)) then '' else concat(' and about ', f:count(round(number($busiest/@clients))), if (round(number($busiest/@clients)) = 1) then ' client' else ' clients')"/>
  <xsl:variable name="robot-share" select="if ($total gt 0) then concat(f:to-percent($robots div $total), ' from robots and tools') else ()"/>
  <dl class="key-metrics" id="trend-metrics">
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="if ($several) then 'Requests a day' else 'Requests'"/>
      <xsl:with-param name="value" select="f:count(if ($several) then round(sum($counted/slot/@count/xs:integer(.)) div count($counted)) else $total)"/>
      <xsl:with-param name="detail" select="if ($several) then string-join((
                                             if (empty($complete)) then concat('Average of ', count($counted), ' days, none complete')
                                             else if (count($complete) = count($trends)) then concat('Average of ', count($complete), ' days')
                                             else concat('Average of ', count($complete), ' complete ', if (count($complete) = 1) then 'day' else 'days', ' of ', count($trends)),
                                             $robot-share), '; ')
                                           else $robot-share"/>
    </xsl:call-template>
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Server errors'"/>
      <xsl:with-param name="value" select="if ($total gt 0) then f:to-percent($errors div $total) else ()"/>
      <xsl:with-param name="detail" select="concat(f:count($errors), if ($errors = 1) then ' request' else ' requests', ' with status 5xx')"/>
      <xsl:with-param name="warning" select="$errors gt 0"/>
    </xsl:call-template>
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Busiest hour'"/>
      <xsl:with-param name="value" select="if (exists($busiest)) then string($busiest/@time) else ()"/>
      <xsl:with-param name="detail" select="if (empty($busiest)) then ()
                                           else if ($several) then concat(f:trend-number($busiest/@count), if ($busiest/@count = '1') then ' request' else ' requests', $clients, ' on average; up to ',
                                                                          f:count($highest/@count), ', on ', f:trend-day-name($highest/@day))
                                           else concat(f:count($busiest/@count), if ($busiest/@count = '1') then ' request' else ' requests', $clients)"/>
    </xsl:call-template>
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Quietest hour'"/>
      <xsl:with-param name="value" select="if (exists($quietest)) then string($quietest/@time) else ()"/>
      <xsl:with-param name="detail" select="if (exists($quietest)) then concat(f:trend-number($quietest/@count), if ($quietest/@count = '1') then ' request' else ' requests', if ($several) then ' in the hour on average' else ' in the hour') else ()"/>
      <xsl:with-param name="zero-muted" select="false()"/>
    </xsl:call-template>
  </dl>
</xsl:template>

<!-- What a summary covers, when not the whole file or not every request, and the requests of other days -->
<xsl:template match="request-trend" mode="bzadmin-trend-coverage">
  <xsl:param name="hours" as="element(slot)*"/>
  <xsl:param name="several" as="xs:boolean" select="false()"/>
  <xsl:variable name="who" select="if ($several) then concat(@name, ': ') else ''"/>
  <xsl:if test="@from">
    <div class="warning callout">
      <p><svg-icon name="warning"/><xsl:text> </xsl:text><xsl:value-of select="$who"/>The file is larger than a summary reads: the trends cover its last <xsl:value-of select="f:size(@read)"/> of <xsl:value-of select="f:size(@size)"/><xsl:if test="@first">, from <xsl:value-of select="f:request-time(@first)"/></xsl:if>, not the whole file.</p>
    </div>
  </xsl:if>
  <xsl:if test="@stopped">
    <div class="warning callout">
      <p><svg-icon name="warning"/><xsl:text> </xsl:text><xsl:value-of select="$who"/>
      <xsl:choose>
        <xsl:when test="@stopped = 'invalid' and @lines = '0'">This file cannot be read as gzip: it is not a gzip archive, or it is corrupt.</xsl:when>
        <xsl:when test="@stopped = 'invalid'">The archive is corrupt after <xsl:value-of select="f:size(@read)"/>: the trends cover the requests before.</xsl:when>
        <xsl:when test="@stopped = 'ends-early'">The archive ends early: it may still be being compressed, or it was cut short. The trends cover the requests before.</xsl:when>
        <xsl:otherwise>Reading stopped after <xsl:value-of select="f:size(@read)"/> of uncompressed text, the most that a summary reads: the trends cover the first part of the archive<xsl:if test="@last">, up to <xsl:value-of select="f:request-time(@last)"/></xsl:if>.</xsl:otherwise>
      </xsl:choose></p>
    </div>
  </xsl:if>
  <xsl:if test="number(@outside) gt 0">
    <div class="warning callout">
      <p><svg-icon name="warning"/><xsl:text> </xsl:text><xsl:value-of select="$who"/><xsl:value-of select="f:count(@outside)"/><xsl:value-of select="if (@outside = '1') then ' request is' else ' requests are'"/> not shown: a summary covers at most 15 days from the first request.</p>
    </div>
  </xsl:if>
  <xsl:variable name="others" select="sum(buckets/bucket/@count/xs:integer(.)) - sum($hours/@count/xs:integer(.))"/>
  <xsl:if test="$others gt 0 and not($several)">
    <p class="muted"><xsl:value-of select="f:count($others)"/><xsl:value-of select="if ($others = 1) then ' request of this file is' else ' requests of this file are'"/> on other days: the trends show one day, from midnight in the time zone of the server, as the chart by hour of the Requests view.</p>
  </xsl:if>
  <xsl:if test="@recognized = '0'">
    <p class="warning callout"><xsl:value-of select="$who"/><xsl:value-of select="if (@lines = '0') then 'The file has no complete line.' else 'No line of this file is a request in the extended NCSA or NCSA format.'"/></p>
  </xsl:if>
</xsl:template>

<!--
  The lines that the trends leave out, of the files with requests: those that are not requests and
  those whose time cannot be read, in one callout for all the days
-->
<xsl:template name="bzadmin-trend-missing">
  <xsl:param name="trends" as="element(request-trend)*"/>
  <xsl:variable name="missing" select="sum(for $t in $trends return xs:integer($t/@lines) - xs:integer($t/@recognized) + xs:integer(($t/@no-time, 0)[1]))"/>
  <xsl:if test="$missing gt 0">
    <p class="info callout"><xsl:value-of select="f:count($missing)"/><xsl:value-of select="if ($missing = 1) then ' line is' else ' lines are'"/> missing from the trends: not a request, or a time that cannot be read.</p>
  </xsl:if>
</xsl:template>

<!--
  The day and time zone of the summaries, as in the chart by hour of the Requests view:
  '2026-12-09 · Australia/Sydney (UTC+11:00)', or '3 days · Australia/Sydney (UTC+11:00)'
-->
<xsl:template match="request-trend" mode="bzadmin-trend-period">
  <xsl:param name="days" as="element(day)*"/>
  <xsl:variable name="day" select="f:trend-date(.)"/>
  <xsl:variable name="offset" select="substring(buckets/bucket[substring(@start, 1, 10) = $day][1]/@start, 20)"/>
  <xsl:variable name="utc" select="if ($offset = 'Z') then 'UTC' else concat('UTC', $offset)"/>
  <p class="muted"><xsl:value-of select="if (count($days) gt 1) then concat(count($days), ' days, from ', f:trend-day-name($days[1]/@date), ' to ', f:trend-day-name($days[last()]/@date)) else $day"/>
    <xsl:text> · </xsl:text><xsl:value-of select="if (@zone = ('Z', 'UTC', $offset)) then $utc else concat(@zone, ' (', $utc, ')')"/></p>
</xsl:template>

<!--
  The table by hour: the same values as the charts, for the hours covered; for one file, each hour
  with a link to its requests; for several days, their average
-->
<xsl:template name="bzadmin-trend-hours">
  <xsl:param name="trend" as="element(request-trend)?"/>
  <xsl:param name="hours" as="element(slot)*"/>
  <xsl:param name="proxy" as="xs:boolean"/>
  <xsl:param name="days" as="xs:integer"/>
  <section class="panel trend-hours">
    <details id="trend-hours-table">
      <summary>By hour, as a table<xsl:if test="$days gt 1">: the average of <xsl:value-of select="$days"/> days</xsl:if></summary>
      <div class="table-scroll" tabindex="0" role="group" aria-label="Trends by hour"><sortable-table>
      <table class="basic-table" aria-label="Trends by hour">
        <thead><tr><th>Hour</th><th class="number">Requests</th><th class="number">2xx</th><th class="number">3xx</th><th class="number">4xx</th><th class="number">5xx</th><th class="number">Sent</th><th class="number">Robots and tools</th><th class="number">Active clients</th></tr></thead>
        <tbody>
          <xsl:for-each select="reverse($hours[not(@uncovered)])">
            <xsl:variable name="label" select="string(@label)"/>
            <tr><td data-sort="{@label}"><xsl:choose>
                <xsl:when test="exists($trend) and number(@count) gt 0"><a href="{f:to-path('/bzadmin/logs/requests')}?id={$trend/@id}&amp;hour={@hour}" title="Analyse the requests in this hour, on any day"><xsl:value-of select="$label"/></a></xsl:when>
                <xsl:otherwise><xsl:value-of select="$label"/></xsl:otherwise>
              </xsl:choose></td>
              <td class="number" data-sort="{@count}"><xsl:value-of select="f:trend-number(@count)"/></td>
              <xsl:for-each select="@count-2xx, @count-3xx, @count-4xx, @count-5xx">
                <td class="number" data-sort="{.}"><xsl:value-of select="f:trend-number(.)"/></td>
              </xsl:for-each>
              <td class="number" data-sort="{@bytes}"><xsl:value-of select="f:size(@bytes)"/></td>
              <td class="number" data-sort="{@robots}"><xsl:value-of select="f:trend-number(@robots)"/></td>
              <td class="number" data-sort="{@clients}"><xsl:value-of select="if ($proxy) then '—' else if (number(@clients) = 0) then '0' else concat('About ', f:count(@clients))"/></td>
            </tr>
          </xsl:for-each>
        </tbody>
      </table>
      </sortable-table></div>
    </details>
  </section>
</xsl:template>

</xsl:stylesheet>
