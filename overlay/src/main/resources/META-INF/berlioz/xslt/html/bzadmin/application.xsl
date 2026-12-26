<?xml version="1.0"?>
<!--
  Display the application level information
-->
<xsl:stylesheet version="2.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                              xmlns:f="http://pageseeder.org/berlioz/xslt/function"
                              xmlns:xs="http://www.w3.org/2001/XMLSchema"
                              exclude-result-prefixes="#all">

<!--
  Returns the view of the application selected by the 'view' parameter: 'overview' (the default),
  'performance' and 'status-codes' (the generator statistics; 'statistics' for 'performance', the
  name of the view before it was split), 'libraries' or 'security'
-->
<xsl:function name="f:application-view" as="xs:string">
  <xsl:param name="root" as="node()"/>
  <xsl:variable name="view" select="string($root/root/header/http-parameters/parameter[@name = 'view'][1])"/>
  <xsl:sequence select="if ($view = ('performance', 'statistics')) then 'performance'
                        else if ($view = ('status-codes', 'libraries', 'security')) then $view
                        else 'overview'"/>
</xsl:function>

<!-- The views of the application, selected by the 'view' parameter -->
<xsl:template match="content[@name='summary']" mode="bzadmin-secondary-nav">
  <xsl:variable name="view" select="f:application-view(root(.))"/>
  <xsl:variable name="path" select="/root/header/location/@path"/>
  <xsl:for-each select="('overview', 'performance', 'status-codes', 'libraries', 'security')">
    <xsl:call-template name="bzadmin-secondary-link">
      <xsl:with-param name="href"   select="concat($path, '?view=', if (. = 'overview') then '' else .)"/>
      <xsl:with-param name="label"  select="if (. = 'status-codes') then 'Status codes' else concat(upper-case(substring(., 1, 1)), substring(., 2))"/>
      <xsl:with-param name="active" select=". = $view"/>
    </xsl:call-template>
  </xsl:for-each>
</xsl:template>

<!--
  Display the view of the application selected by the 'view' parameter: the overview by default,
  the generator statistics (performance or status codes), the libraries or the security checks.
-->
<xsl:template match="content[@name='summary']" mode="bzadmin-content">
  <xsl:variable name="view" select="f:application-view(root(.))"/>
  <div id="application-details">
    <xsl:choose>
      <xsl:when test="$view = ('performance', 'status-codes')">
        <xsl:apply-templates select="../content[@name = 'statistics']" mode="bzadmin-application"/>
      </xsl:when>
      <xsl:when test="$view = 'libraries'">
        <xsl:apply-templates select="../content[@name = 'libraries']" mode="bzadmin-application"/>
      </xsl:when>
      <xsl:when test="$view = 'security'">
        <xsl:apply-templates select="../content[@name = 'security']" mode="bzadmin-application"/>
      </xsl:when>
      <xsl:otherwise>
        <xsl:apply-templates select="." mode="bzadmin-application"/>
      </xsl:otherwise>
    </xsl:choose>
  </div>
</xsl:template>

<!-- The statistics, libraries and security checks are only shown on their own, or in their view of the application -->
<xsl:template match="content[@name='statistics' or @name='libraries' or @name='security']" mode="bzadmin-content">
  <xsl:if test="not(../content[@name='summary'])">
    <xsl:apply-templates select="." mode="bzadmin-application"/>
  </xsl:if>
</xsl:template>

<!--
  Display the versions of the components, the detected integrations and the reload status
-->
<xsl:template match="content[@name='summary']" mode="bzadmin-application">
<xsl:for-each select="application-summary">
<section id="summary" class="application-overview">
  <h2>Overview</h2>
  <xsl:variable name="summary" select="."/>
  <dl class="key-metrics" id="application-metrics">
    <xsl:for-each select="('mode', 'services', 'configuration', 'berlioz')">
      <xsl:variable name="name" select="."/>
      <xsl:variable name="label" select="if (. = 'mode') then 'Mode' else if (. = 'services') then 'Services' else if (. = 'configuration') then 'Configuration' else 'Berlioz'"/>
      <xsl:variable name="state" select="string($summary/status/@*[name() = $name])"/>
      <xsl:call-template name="bzadmin-key-metric">
        <xsl:with-param name="label" select="$label"/>
        <xsl:with-param name="value" select="if (. = 'mode') then string($summary/@mode)
          else if (. = 'berlioz') then string($summary/component[@name = 'berlioz']/@version)
          else if (. = 'configuration' and $state = 'ready') then concat($summary/status/@properties, ' properties')
          else if ($state = 'none') then 'No file'
          else if ($state = 'ready') then 'Ready' else if ($state = 'pending') then 'Pending' else if ($state = 'reload-failed') then 'Reload failed' else if ($state = 'startup-failed') then 'Startup failed' else 'Unknown'"/>
        <xsl:with-param name="status-icon" select="if ($state = 'ready') then 'ok' else if ($state = ('reload-failed', 'startup-failed')) then 'warning' else ()"/>
        <xsl:with-param name="zero-muted" select="false()"/>
        <xsl:with-param name="warning" select="$state = ('reload-failed', 'startup-failed')"/>
        <xsl:with-param name="info" as="node()*">
          <button type="button" class="info-button link-button" popovertarget="application-info-{$name}" aria-label="About {$label}"><svg-icon name="info-circle"/></button>
        </xsl:with-param>
      </xsl:call-template>
    </xsl:for-each>
  </dl>
  <p id="application-info-mode" class="info-popover" popover="">The Berlioz mode used to select mode-specific configuration. <a href="{f:to-path('/bzadmin/config')}">View configuration</a>.</p>
  <p id="application-info-services" class="info-popover" popover="">
    <xsl:choose>
      <xsl:when test="status/@services = 'ready'">The service registry is loaded.</xsl:when>
      <xsl:when test="status/@services = 'pending'">The service registry is waiting to load.</xsl:when>
      <xsl:when test="status/@services = 'reload-failed'">Berlioz keeps running the previous valid registry. <a href="{f:to-path('/bzadmin/logs')}">Check the logs</a> for the failure.</xsl:when>
      <xsl:when test="status/@services = 'startup-failed'">The service registry could not be loaded. <a href="{f:to-path('/bzadmin/logs')}">Check the logs</a> for the failure.</xsl:when>
      <xsl:otherwise>The service load status is not recognised.</xsl:otherwise>
    </xsl:choose>
    <xsl:text> Reload this page to update. </xsl:text><a href="{f:to-path('/bzadmin/services')}">View services</a>.
  </p>
  <p id="application-info-configuration" class="info-popover" popover="">
    <xsl:choose>
      <xsl:when test="status/@configuration = 'ready'">The tick means global properties were loaded, not that their values were validated. Berlioz option defaults are listed on the Configuration page.</xsl:when>
      <xsl:when test="status/@configuration = 'pending'">The global configuration is waiting to load.</xsl:when>
      <xsl:when test="status/@configuration = 'reload-failed'">The last reload failed: Berlioz keeps the last valid configuration. The Configuration page shows the file that failed.</xsl:when>
      <xsl:when test="status/@configuration = 'startup-failed'">The global configuration could not be loaded: Berlioz uses the default value of every option. The Configuration page shows the file that failed.</xsl:when>
      <xsl:when test="status/@configuration = 'none'">No global configuration file was found.</xsl:when>
      <xsl:otherwise>The configuration load status is not recognised.</xsl:otherwise>
    </xsl:choose>
    <xsl:text> Reload this page to update. </xsl:text><a href="{f:to-path('/bzadmin/config')}">View configuration</a>.
  </p>
  <p id="application-info-berlioz" class="info-popover" popover="">The version of the Berlioz framework reported by the running application. An unavailable version is not a health warning. <a href="{f:to-path('/bzadmin/application')}?view=libraries">Browse libraries</a>.</p>
  <div class="application-overview-grid">
    <section class="panel" aria-labelledby="application-runtime-title">
      <h3 id="application-runtime-title">Runtime components</h3>
      <p class="muted">Versions reported by the running application.</p>
      <div class="table-scroll" tabindex="0" role="group" aria-label="Application versions"><table class="summary-table" aria-label="Application versions">
        <tbody>
          <xsl:for-each select="component">
            <tr data-component="{@name}">
              <th><xsl:value-of select="f:component-label(@name)"/></th>
              <td>
                <xsl:choose>
                  <!-- As the processor identifies itself, e.g. SAXON HE 12.10 -->
                  <xsl:when test="@name = 'xslt'">
                    <xsl:value-of select="if (@product or @version) then string-join((@product, @version), ' ') else ()"/>
                    <xsl:if test="not(@product or @version)"><xsl:sequence select="f:not-available()"/></xsl:if>
                  </xsl:when>
                  <xsl:otherwise>
                    <xsl:value-of select="@version"/>
                    <xsl:if test="not(@product or @version)"><xsl:sequence select="f:not-available()"/></xsl:if>
                    <xsl:if test="@product"><xsl:if test="@version"><xsl:text> </xsl:text></xsl:if><span class="muted"><xsl:value-of select="@product"/></span></xsl:if>
                  </xsl:otherwise>
                </xsl:choose>
                <xsl:if test="@vendor"> (<xsl:value-of select="@vendor"/>)</xsl:if>
                <xsl:if test="@xslt-version"><xsl:text> </xsl:text><span class="tag">XSLT <xsl:value-of select="@xslt-version"/></span></xsl:if>
                <xsl:if test="@servlet-api"><xsl:text> </xsl:text><span class="tag">Servlet <xsl:value-of select="@servlet-api"/></span></xsl:if>
                <xsl:if test="@welcome-servlets">
                  <p class="muted container-welcome">Welcome files: <xsl:value-of select="if (@welcome-servlets = 'true') then 'also from servlets'
                    else if (@welcome-servlets = 'exact') then 'also from servlets with an exact mapping' else 'static files only'"/>, <xsl:value-of select="if (@redirect-welcome = 'true') then 'by redirect' else 'by forward'"/>.</p>
                </xsl:if>
                <xsl:if test="@factory"><details class="component-details"><summary>Technical details</summary><code><xsl:value-of select="@factory"/></code></details></xsl:if>
              </td>
            </tr>
          </xsl:for-each>
          <xsl:if test="not(component[@name = 'container'])">
            <tr data-component="container"><th>Servlet container</th><td>Unknown: the container does not identify itself to Berlioz</td></tr>
          </xsl:if>
          <xsl:if test="not(component[@name = 'xslt'])">
            <tr data-component="xslt"><th>XSLT processor</th><td>None: Berlioz cannot create its transformer factory</td></tr>
          </xsl:if>
        </tbody>
      </table></div>

    </section>
    <section class="panel" aria-labelledby="application-integrations-title">
      <h3 id="application-integrations-title">Integrations</h3>
      <p class="muted">Capabilities detected in this host application.</p>
      <div class="table-scroll" tabindex="0" role="group" aria-label="Application integrations"><table class="summary-table application-integrations-table" aria-label="Application integrations"><tbody>
        <xsl:for-each select="logging">
          <tr><th scope="row">Logs</th><td>
            <strong><xsl:value-of select="@backend"/></strong>
            <p><xsl:value-of select="if (@recent-events = 'true') then 'Recent event capture is available.' else 'This backend does not provide recent event capture. Log files may still be available.'"/></p>
            <xsl:choose>
              <xsl:when test="@configuration = 'writing'"><p class="logging-configuration"><svg-icon name="ok"/> Logging writes events.</p></xsl:when>
              <xsl:when test="@configuration = ('problems', 'not-writing')">
                <p class="logging-configuration"><span class="tag warning"><xsl:value-of select="if (@configuration = 'problems') then 'Logging problems' else 'Logging writes nowhere'"/></span>
                <xsl:text> </xsl:text><a href="{f:to-path('/bzadmin/logs')}?view=config">See the logging configuration</a>.</p>
              </xsl:when>
            </xsl:choose>
          </td></tr>
        </xsl:for-each>
        <tr><th scope="row">Caches</th><td>
          <xsl:choose>
            <xsl:when test="cache-provider"><ul class="application-providers"><xsl:for-each select="cache-provider"><li>
              <strong><xsl:value-of select="@label"/></strong>
              <xsl:choose>
                <xsl:when test="@failed"><p><span class="tag warning">Manager discovery failed</span> Open Caches for details.</p></xsl:when>
                <xsl:otherwise><p><xsl:value-of select="@managers"/> manager<xsl:if test="@managers != 1">s</xsl:if> detected.</p></xsl:otherwise>
              </xsl:choose>
            </li></xsl:for-each></ul></xsl:when>
            <xsl:otherwise>No cache provider detected.</xsl:otherwise>
          </xsl:choose>
        </td></tr>
      <xsl:for-each select="access[@ceiling]">
        <tr><th scope="row">Access ceiling</th><td>
          <p><code><xsl:value-of select="@ceiling"/></code>
            <xsl:choose>
              <xsl:when test="@ceiling-source = 'default'">, the default: <code>berlioz.admin.access</code> is not set.</xsl:when>
              <xsl:otherwise>, from <code>berlioz.admin.access</code>.</xsl:otherwise>
            </xsl:choose>
            <xsl:choose>
              <xsl:when test="@ceiling = 'view'"> Operations are disabled, whatever the permissions the application grants.</xsl:when>
              <xsl:otherwise> The permissions the application grants apply.</xsl:otherwise>
            </xsl:choose>
          </p>
          <p class="muted">This request can <xsl:value-of select="if (@permission = 'operate') then 'view and operate' else 'view only'"/>.</p>
        </td></tr>
      </xsl:for-each>
      <xsl:for-each select="access">
        <tr><th scope="row">Access</th><td><details class="application-access"><summary>Access configuration</summary>
          <p>Host access attribute<xsl:if test="@roles = 'true'">, container roles</xsl:if><xsl:if test="@fallback-login = 'true'">, fallback login</xsl:if>.</p>
          <p>Configured mechanisms do not identify which one authorised this request. The host can supply an access attribute.</p>
          <a href="{f:to-path('/bzadmin/config')}">View configuration</a>
        </details></td></tr>
      </xsl:for-each>
      </tbody></table></div>
    </section>
  </div>
</section>
</xsl:for-each>
</xsl:template>

<!--
  Returns the label of a component of the application summary
-->
<xsl:function name="f:component-label" as="xs:string">
  <xsl:param name="name" as="xs:string"/>
  <xsl:sequence select="if ($name = 'bzadmin') then 'Berlioz administration'
                   else if ($name = 'berlioz') then 'Berlioz'
                   else if ($name = 'java') then 'Java'
                   else if ($name = 'xslt') then 'XSLT processor'
                   else if ($name = 'container') then 'Servlet container'
                   else $name"/>
</xsl:function>

<!--
  Returns the class that mutes a zero value of the statistics table, preceded by a space
-->
<xsl:function name="f:muted-zero" as="xs:string">
  <xsl:param name="value" as="attribute()?"/>
  <xsl:sequence select="if (number($value) = 0) then ' muted' else ''"/>
</xsl:function>

<!--
  The statuses of the generator statistics, in the order of their code: Berlioz writes the count of
  each status a generator returned as an attribute of `status`, named after its `ContentStatus`
  in lower case (`not_found`), without its code. Mirrors `ContentStatus` (DiagnosticsXsltTest checks it).
  The status codes view always shows the likely codes (`@always`), even when no generator returned them.
-->
<xsl:variable name="bzadmin-statuses" as="element(status)+">
  <status name="ok"                              code="200" reason="OK" always="true"/>
  <status name="created"                         code="201" reason="Created"/>
  <status name="accepted"                        code="202" reason="Accepted"/>
  <status name="non_authoritative_information"   code="203" reason="Non-Authoritative Information"/>
  <status name="no_content"                      code="204" reason="No Content"/>
  <status name="reset_content"                   code="205" reason="Reset Content"/>
  <status name="multiple_choice"                 code="300" reason="Multiple Choices"/>
  <status name="moved_permanently"               code="301" reason="Moved Permanently" always="true"/>
  <status name="found"                           code="302" reason="Found" always="true"/>
  <status name="see_other"                       code="303" reason="See Other"/>
  <status name="temporary_redirect"              code="307" reason="Temporary Redirect"/>
  <status name="permanent_redirect"              code="308" reason="Permanent Redirect"/>
  <status name="bad_request"                     code="400" reason="Bad Request" always="true"/>
  <status name="unauthorized"                    code="401" reason="Unauthorized"/>
  <status name="forbidden"                       code="403" reason="Forbidden"/>
  <status name="not_found"                       code="404" reason="Not Found" always="true"/>
  <status name="method_not_allowed"              code="405" reason="Method Not Allowed"/>
  <status name="not_acceptable"                  code="406" reason="Not Acceptable"/>
  <status name="request_timeout"                 code="408" reason="Request Timeout"/>
  <status name="conflict"                        code="409" reason="Conflict"/>
  <status name="gone"                            code="410" reason="Gone"/>
  <status name="length_required"                 code="411" reason="Length Required"/>
  <status name="payload_too_large"               code="413" reason="Payload Too Large"/>
  <status name="uri_too_long"                    code="414" reason="URI Too Long"/>
  <status name="unsupported_media_type"          code="415" reason="Unsupported Media Type"/>
  <status name="unprocessable_entity"            code="422" reason="Unprocessable Entity"/>
  <status name="locked"                          code="423" reason="Locked"/>
  <status name="failed_dependency"               code="424" reason="Failed Dependency"/>
  <status name="precondition_required"           code="428" reason="Precondition Required"/>
  <status name="too_many_requests"               code="429" reason="Too Many Requests"/>
  <status name="request_header_fields_too_large" code="431" reason="Request Header Fields Too Large"/>
  <status name="unavailable_for_legal_reasons"   code="451" reason="Unavailable For Legal Reasons"/>
  <status name="internal_server_error"           code="500" reason="Internal Server Error" always="true"/>
  <status name="not_implemented"                 code="501" reason="Not Implemented"/>
  <status name="bad_gateway"                     code="502" reason="Bad Gateway"/>
  <status name="service_unavailable"             code="503" reason="Service Unavailable"/>
  <status name="gateway_timeout"                 code="504" reason="Gateway Timeout"/>
  <status name="insufficient_storage"            code="507" reason="Insufficient Storage"/>
</xsl:variable>

<!-- The classes of statuses: 2 for 2xx, etc. -->
<xsl:variable name="bzadmin-status-classes" as="element(class)+">
  <class code="2" label="Success"/>
  <class code="3" label="Redirection"/>
  <class code="4" label="Client error"/>
  <class code="5" label="Server error"/>
</xsl:variable>

<!--
  Returns the class of a status count attribute of the generator statistics (2 for `ok`), empty if
  the status is unknown
-->
<xsl:function name="f:status-class" as="xs:integer?">
  <xsl:param name="count" as="attribute()"/>
  <xsl:sequence select="$bzadmin-statuses[@name = local-name($count)]/(xs:integer(@code) idiv 100)"/>
</xsl:function>

<!--
  Returns the sum of the status counts of a class (2 for 2xx)
-->
<xsl:function name="f:status-class-count" as="xs:double">
  <xsl:param name="counts" as="attribute()*"/>
  <xsl:param name="class"  as="xs:integer"/>
  <xsl:sequence select="sum($counts[f:status-class(.) = $class])"/>
</xsl:function>

<!--
  Returns a status count of the statistics table: empty when there is none
-->
<xsl:function name="f:status-count" as="xs:string">
  <xsl:param name="count" as="xs:double"/>
  <xsl:sequence select="if ($count = 0) then '' else f:count($count)"/>
</xsl:function>

<!--
  Returns a bar of the classes of statuses, 2xx to 5xx, each as wide as its share, but at least 6% so
  that a few errors among many calls can be seen (the view box is as wide as the sum of the widths).
  The counts are the text alternative and the tooltip. Empty without any status.
-->
<xsl:function name="f:status-bar" as="element(span)?">
  <xsl:param name="counts" as="attribute()*"/>
  <xsl:variable name="classes" select="$bzadmin-status-classes[f:status-class-count($counts, xs:integer(@code)) gt 0]"/>
  <xsl:variable name="values" select="for $c in $classes return f:status-class-count($counts, xs:integer($c/@code))" as="xs:double*"/>
  <xsl:variable name="widths" select="for $v in $values return max((round($v div sum($values) * 1000) div 10, 6))" as="xs:double*"/>
  <xsl:if test="exists($classes)">
    <xsl:variable name="label" select="string-join(for $i in 1 to count($classes) return concat($classes[$i]/@code, 'xx: ', f:count($values[$i])), ', ')"/>
    <span class="status-bar" role="img" aria-label="{$label}" title="{$label}">
      <svg viewBox="0 0 {format-number(sum($widths), '0.0')} 1" preserveAspectRatio="none" aria-hidden="true">
        <xsl:for-each select="$classes">
          <xsl:variable name="i" select="position()"/>
          <rect class="status-{@code}xx" x="{format-number(sum($widths[position() lt $i]), '0.0')}" width="{format-number($widths[$i], '0.0')}" height="1"/>
        </xsl:for-each>
      </svg>
    </span>
  </xsl:if>
</xsl:function>

<!--
  Returns the error rate written over a bar of statuses: the share of client and server errors
  together, with two decimals under 1%. Empty without any error.
-->
<xsl:function name="f:status-error-rate" as="element(span)?">
  <xsl:param name="counts" as="attribute()*"/>
  <xsl:variable name="all" select="sum(for $c in $bzadmin-status-classes return f:status-class-count($counts, xs:integer($c/@code)))" as="xs:double"/>
  <xsl:variable name="errors" select="f:status-class-count($counts, 4) + f:status-class-count($counts, 5)" as="xs:double"/>
  <xsl:if test="$errors gt 0">
    <span class="status-error-rate"><xsl:value-of select="f:status-share($errors, $all)"/> errors</span>
  </xsl:if>
</xsl:function>

<!--
  Returns a share of calls with a status, with two decimals under 1%, and never 0% for some or 100%
  for less than all, so that a few errors among many calls are not rounded away (as `formatShare` in
  statuses.js)
-->
<xsl:function name="f:status-share" as="xs:string">
  <xsl:param name="count" as="xs:double"/>
  <xsl:param name="all"   as="xs:double"/>
  <xsl:variable name="share" select="if ($all gt 0) then $count div $all else 0" as="xs:double"/>
  <xsl:sequence select="if ($share gt 0 and $share lt 0.0001) then '&lt;0.01%'
                        else if ($share lt 1 and $share ge 0.9995) then '&gt;99.9%'
                        else format-number($share, if ($share gt 0 and $share lt 0.01) then '0.00%' else '0.0%')"/>
</xsl:function>

<!--
  Returns the bar of the classes of statuses, under the error rate, in a button that opens the
  popover of the status codes (#statistics-statuses), which bzadmin-application.js fills from
  `data-statuses`: `200 OK=9998,404 Not Found=2`. Empty without any status.
-->
<xsl:function name="f:status-button" as="element(button)?">
  <xsl:param name="counts" as="attribute()*"/>
  <xsl:param name="label"  as="xs:string"/>
  <xsl:variable name="statuses" as="xs:string*">
    <xsl:for-each select="$bzadmin-statuses">
      <xsl:variable name="count" select="sum($counts[local-name() = current()/@name])"/>
      <xsl:if test="$count gt 0"><xsl:sequence select="concat(@code, ' ', @reason, '=', format-number($count, '0'))"/></xsl:if>
    </xsl:for-each>
  </xsl:variable>
  <xsl:if test="exists($statuses)">
    <button type="button" class="status-button" popovertarget="statistics-statuses" data-label="{$label}" data-statuses="{string-join($statuses, ',')}">
      <xsl:sequence select="f:status-error-rate($counts), f:status-bar($counts)"/>
      <span class="visually-hidden">Status codes of <xsl:value-of select="$label"/></span>
    </button>
  </xsl:if>
</xsl:function>

<!--
  Returns the sort key of a bar of statuses: the share of server errors, then of client errors, each
  in millionths and rounded up so that any error counts. Empty without any status.
-->
<xsl:function name="f:status-sort-key" as="xs:string">
  <xsl:param name="counts" as="attribute()*"/>
  <xsl:variable name="all" select="sum(for $c in $bzadmin-status-classes return f:status-class-count($counts, xs:integer($c/@code)))" as="xs:double"/>
  <xsl:sequence select="if ($all = 0) then ''
                        else format-number(ceiling(f:status-class-count($counts, 5) div $all * 1000000) * 10000000
                                           + ceiling(f:status-class-count($counts, 4) div $all * 1000000), '0')"/>
</xsl:function>

<!--
  Returns the package of the rows of the generator statistics selected by the 'package' parameter,
  empty for all the rows
-->
<xsl:function name="f:statistics-package" as="xs:string">
  <xsl:param name="root" as="node()"/>
  <xsl:sequence select="normalize-space($root/root/header/http-parameters/parameter[@name = 'package'][1])"/>
</xsl:function>

<!--
  Returns the package of a generator, as its class is shown (see f:generator-class), empty for the
  default package
-->
<xsl:function name="f:generator-package" as="xs:string">
  <xsl:param name="generator" as="xs:string?"/>
  <xsl:variable name="class" select="f:generator-class($generator)"/>
  <xsl:sequence select="if (contains($class, '.')) then replace($class, '\.[^.]*$', '') else ''"/>
</xsl:function>

<!--
  Returns whether a generator is in a package or one of its subpackages
-->
<xsl:function name="f:in-package" as="xs:boolean">
  <xsl:param name="generator" as="xs:string?"/>
  <xsl:param name="package" as="xs:string"/>
  <xsl:variable name="own" select="f:generator-package($generator)"/>
  <xsl:sequence select="$own = $package or starts-with($own, concat($package, '.'))"/>
</xsl:function>

<!--
  Returns the packages above a package that can be selected, outermost first: not those that only
  name a domain suffix, such as `com`, `org`, `au.com` or `nz.co` (one segment, or a country code then
  a common second-level label)
-->
<xsl:function name="f:parent-packages" as="xs:string*">
  <xsl:param name="package" as="xs:string"/>
  <xsl:variable name="segments" select="tokenize($package, '\.')"/>
  <xsl:for-each select="2 to count($segments) - 1">
    <xsl:variable name="n" select="."/>
    <xsl:if test="not($n = 2 and string-length($segments[1]) = 2
                      and $segments[2] = ('ac', 'co', 'com', 'edu', 'gov', 'govt', 'net', 'org'))">
      <xsl:sequence select="string-join($segments[position() le $n], '.')"/>
    </xsl:if>
  </xsl:for-each>
</xsl:function>

<!--
  Display the generator statistics in the selected view: performance or status codes. The 'package'
  parameter filters the rows of the table, and its totals; the key metrics remain application-wide,
  which #statistics-scope says in the filter panel when the rows are filtered.
-->
<xsl:template match="content[@name='statistics']" mode="bzadmin-application">
<xsl:variable name="view" select="f:application-view(root(.))"/>
<xsl:variable name="package" select="f:statistics-package(root(.))"/>
<xsl:variable name="query" select="string-join((if ($view = 'status-codes') then 'view=status-codes' else (),
                                                 if ($package != '') then concat('package=', encode-for-uri($package)) else ()), '&amp;')"/>
<section>
  <h2>Generator <xsl:value-of select="if ($view = 'status-codes') then 'status codes' else 'performance'"/></h2>
  <xsl:apply-templates select="statistics" mode="bzadmin-application-key-metrics"/>
  <p class="actions">
    <button type="button" data-href="{f:to-path('/bzadmin/application/statistics')}{if ($query != '') then concat('?', $query) else ''}" id="refresh-statistics" class="button hollow"><svg-icon name="refresh"/> Refresh</button>
    <xsl:apply-templates select="statistics/@since" mode="bzadmin-application-since"/>
    <button type="button" data-href="{f:xml-url('/bzadmin/api/application/statistics/reset')}" id="reset-statistics" class="button alert"><svg-icon name="undo"/> Reset statistics</button>
  </p>
  <xsl:for-each select="statistics">
    <xsl:variable name="rows" select="if ($package = '') then statistic else statistic[f:in-package(@generator, $package)]"/>
    <xsl:apply-templates select="." mode="bzadmin-application-filter"/>
    <xsl:if test="$view = 'status-codes'">
      <xsl:apply-templates select="." mode="bzadmin-application-status-overview"><xsl:with-param name="rows" select="$rows"/></xsl:apply-templates>
    </xsl:if>
    <div class="table-scroll" tabindex="0" role="group" aria-label="Generator statistics"><sortable-table>
    <xsl:choose>
      <xsl:when test="$view = 'status-codes'"><xsl:apply-templates select="." mode="bzadmin-application-status-table"><xsl:with-param name="rows" select="$rows"/></xsl:apply-templates></xsl:when>
      <xsl:otherwise><xsl:apply-templates select="." mode="bzadmin-application-performance-table"><xsl:with-param name="rows" select="$rows"/></xsl:apply-templates></xsl:otherwise>
    </xsl:choose>
    </sortable-table></div>
    <!-- One popover for every row, filled when a status bar opens it -->
    <xsl:if test="$view != 'status-codes'">
      <div id="statistics-statuses" class="info-popover status-popover" popover="" role="dialog" aria-label="Status codes" tabindex="-1" autofocus="autofocus"></div>
    </xsl:if>
  </xsl:for-each>
</section>
</xsl:template>

<!--
  The scope of the table and of the key metrics, next to the package filter, hidden unless the rows
  are filtered: the generators shown, of all of them. A status, whose content and visibility are
  updated in place when the statistics are refreshed or filtered (#statistics-scope).
-->
<xsl:template match="statistics" mode="bzadmin-application-scope">
  <xsl:variable name="package" select="f:statistics-package(root(.))"/>
  <xsl:variable name="shown" select="count(statistic[f:in-package(@generator, $package)])"/>
  <span id="statistics-scope" class="statistics-scope" role="status">
    <xsl:choose>
      <xsl:when test="$package = ''"><xsl:attribute name="hidden">hidden</xsl:attribute></xsl:when>
      <xsl:otherwise>
        <xsl:value-of select="concat('Showing ', f:count($shown), ' of ', f:count(count(statistic)),
                                     if (count(statistic) = 1) then ' generator' else ' generators',
                                     '. Key metrics include all.')"/>
      </xsl:otherwise>
    </xsl:choose>
  </span>
</xsl:template>

<!--
  The package filter of the statistics table, in a panel: a GET form of the Application page, which
  bzadmin-application.js submits in place as soon as a package is selected (it hides the button).
  The packages are those of every generator and the packages above them (see f:parent-packages),
  sorted so that each package follows the one above it, with their number of generators, subpackages
  included; and the selected package even when no generator is in it (after a reset).
-->
<xsl:template match="statistics" mode="bzadmin-application-filter">
  <xsl:variable name="view" select="f:application-view(root(.))"/>
  <xsl:variable name="package" select="f:statistics-package(root(.))"/>
  <xsl:variable name="statistics" select="statistic"/>
  <xsl:variable name="own" select="distinct-values(statistic/f:generator-package(@generator)[. != ''])"/>
  <xsl:variable name="packages" select="distinct-values(($own, for $p in $own return f:parent-packages($p), $package)[. != ''])"/>
  <div class="panel">
  <form id="statistics-filter" class="statistics-filter" method="get" action="{f:to-path('/bzadmin/application')}">
    <input type="hidden" name="view" value="{$view}"/>
    <label for="statistics-package">Package</label>
    <!-- Not restored by the browser on reload, so that it shows the package of the address -->
    <select id="statistics-package" name="package" autocomplete="off">
      <option value="">All packages</option>
      <xsl:for-each select="$packages">
        <xsl:sort select="."/>
        <xsl:variable name="name" select="."/>
        <option value="{$name}">
          <xsl:if test="$name = $package"><xsl:attribute name="selected">selected</xsl:attribute></xsl:if>
          <xsl:value-of select="concat($name, ' (', f:count(count($statistics[f:in-package(@generator, $name)])), ')')"/>
        </option>
      </xsl:for-each>
    </select>
    <button type="submit" class="button hollow">Filter<span class="visually-hidden"> generators by package</span></button>
    <xsl:apply-templates select="." mode="bzadmin-application-scope"/>
  </form>
  </div>
</xsl:template>

<!--
  The first cell of a row of the statistics table: the generator, its row highlighted when it is
  slow or returned server errors
-->
<xsl:template match="statistic" mode="bzadmin-application-statistic">
  <xsl:if test="@avg-etag > 10000 or @avg-process > 100000 or f:status-class-count(status/@*, 5) > 0">
    <xsl:attribute name="class">warn</xsl:attribute>
  </xsl:if>
  <td data-sort="{f:generator-class(@generator)}"><xsl:sequence select="f:generator-name(@generator, concat('generator-statistics-', generate-id(.)))"/></td>
</xsl:template>

<!--
  The statistics table in the performance view: the times in microseconds, the share of the time of
  all the generators, a bar of the classes of statuses and the calls. The shares are of every
  generator, not only the rows, so that a package keeps its share when the table is filtered.
-->
<xsl:template match="statistics" mode="bzadmin-application-performance-table">
  <xsl:param name="rows" as="element(statistic)*" select="statistic"/>
  <xsl:variable name="all-time" select="sum(for $s in statistic return f:generator-time($s))" as="xs:double"/>
  <table class="basic-table statistics-table is-panel" aria-label="Generator performance" data-columns="performance">
    <thead>
      <tr>
        <th></th>
        <th colspan="3">ETag (&#xb5;s)</th>
        <th colspan="3">Process (&#xb5;s)</th>
        <th class="time-share">Time <button type="button" class="info-button link-button" popovertarget="statistics-info-time" aria-label="About the share of time"><svg-icon name="info-circle"/></button>
          <span id="statistics-info-time" class="info-popover" popover="">The time of all the calls of a generator, ETag and process, as a share of the time of all the generators, also when the table is filtered by package. A fast generator called often can take more time than the slowest one. XSLT is not included.</span>
        </th>
        <th class="status-share">Status <button type="button" class="info-button link-button" popovertarget="statistics-info-status" aria-label="About the status bars"><svg-icon name="info-circle"/></button>
          <span id="statistics-info-status" class="info-popover" popover="">The statuses returned by a generator, as shares of its calls:
            <xsl:for-each select="$bzadmin-status-classes"><span class="status-legend"><span class="status-key status-{@code}xx"></span><xsl:value-of select="concat(@code, 'xx ', @label)"/></span></xsl:for-each>
            A class with very few calls is drawn wider, so that it can be seen. The error rate, 4xx and 5xx together, is over the bar when there are errors. Point at a bar for the counts, or select it for the status codes. Sorted by share of server errors, then of client errors.</span>
        </th>
        <th></th>
      </tr>
      <tr>
        <th>Generator</th>
        <th class="number">Min</th>
        <th class="number">Max</th>
        <th class="number">Avg</th>
        <th class="number">Min</th>
        <th class="number">Max</th>
        <th class="number">Avg</th>
        <th class="time-share number">Share</th>
        <th class="status-share">By class</th>
        <th class="calls number">Calls</th>
      </tr>
    </thead>
    <tfoot>
      <tr>
        <td></td>
        <td></td>
        <td></td>
        <td></td>
        <td></td>
        <td></td>
        <td></td>
        <td class="time-share"><xsl:value-of select="f:share-of-time(sum(for $s in $rows return f:generator-time($s)), $all-time)"/></td>
        <td class="status-share"><xsl:sequence select="f:status-button($rows/status/@*, if (f:statistics-package(root(.)) = '') then 'all generators' else f:statistics-package(root(.)))"/></td>
        <td class="calls"><xsl:value-of select="f:count(sum($rows/@count))"/></td>
      </tr>
    </tfoot>
    <tbody>
      <xsl:for-each select="$rows">
        <xsl:sort select="f:generator-class(@generator)"/>
      <tr>
        <xsl:apply-templates select="." mode="bzadmin-application-statistic"/>
        <xsl:variable name="etag-trend"    select="if (@avg-last-etag    &gt; @avg-etag*1.2)    then 'up' else if (@avg-last-etag    &lt; @avg-etag*0.8)    then 'down' else ''"/>
        <xsl:variable name="process-trend" select="if (@avg-last-process &gt; @avg-process*1.2) then 'up' else if (@avg-last-process &lt; @avg-process*0.8) then 'down' else ''" />
        <td><xsl:if test="number(@min-etag) = 0"><xsl:attribute name="class">muted</xsl:attribute></xsl:if><xsl:value-of select="f:count(@min-etag)"/></td>
        <td><xsl:if test="number(@max-etag) = 0"><xsl:attribute name="class">muted</xsl:attribute></xsl:if><xsl:value-of select="f:count(@max-etag)"/></td>
        <td class="avg{if (@avg-etag > 10000) then ' mark' else ''}{f:muted-zero(@avg-etag)} {$etag-trend}">
          <span title="Average over the last 10: {if (@avg-last-etag > 0) then f:count(@avg-last-etag) else '&#x2013;'}"><xsl:value-of select="f:count(@avg-etag)"/><svg-icon name="arrow-{$etag-trend}"/></span>
        </td>
        <td><xsl:if test="number(@min-process) = 0"><xsl:attribute name="class">muted</xsl:attribute></xsl:if><xsl:value-of select="f:count(@min-process)"/></td>
        <td><xsl:if test="number(@max-process) = 0"><xsl:attribute name="class">muted</xsl:attribute></xsl:if><xsl:value-of select="f:count(@max-process)"/></td>
        <td class="avg{if (@avg-process > 100000) then ' mark' else ''}{f:muted-zero(@avg-process)} {$process-trend}">
          <span title="Average over the last 10: {if (@avg-last-process > 0) then f:count(@avg-last-process) else '&#x2013;'}"><xsl:value-of select="f:count(@avg-process)"/><svg-icon name="arrow-{$process-trend}"/></span>
        </td>
        <xsl:variable name="time" select="f:generator-time(.)"/>
        <td class="time-share{if ($time = 0) then ' muted' else ''}" data-sort="{format-number($time, '0')}">
          <span title="Total: {format-number($time div 1000, '#,##0.0')} ms"><xsl:value-of select="f:share-of-time($time, $all-time)"/></span>
          <!-- For the eyes only: the percentage says the same -->
          <xsl:if test="$time gt 0"><svg class="share-bar" viewBox="0 0 100 1" preserveAspectRatio="none" aria-hidden="true"><rect width="{format-number($time div $all-time * 100, '0.0#')}" height="1"/></svg></xsl:if>
        </td>
        <xsl:variable name="counts" select="status/@*"/>
        <td class="status-share{if (f:status-class-count($counts, 5) gt 0) then ' mark' else ''}" data-sort="{f:status-sort-key($counts)}"><xsl:sequence select="f:status-button($counts, f:generator-label(@generator))"/></td>
        <td class="calls{f:muted-zero(@count)}"><xsl:value-of select="f:count(@count)"/></td>
      </tr>
      </xsl:for-each>
    </tbody>
  </table>
</xsl:template>

<!--
  The calls of the rows by status in the status codes view, replaced when the statistics are refreshed
  or filtered (#statistics-status-overview): a donut of the classes, then one for each class with its
  codes, so that a few errors among many calls can be seen; a grey ring for a class without any call.
-->
<xsl:template match="statistics" mode="bzadmin-application-status-overview">
  <xsl:param name="rows" as="element(statistic)*" select="statistic"/>
  <xsl:variable name="counts" select="$rows/status/@*"/>
  <xsl:variable name="values" select="for $c in $bzadmin-status-classes return f:status-class-count($counts, xs:integer($c/@code))" as="xs:double*"/>
  <xsl:variable name="all" select="sum($values)" as="xs:double"/>
  <section class="panel status-overview" id="statistics-status-overview" aria-labelledby="statistics-status-overview-title">
    <h3 id="statistics-status-overview-title">Calls by status</h3>
    <ul class="status-donuts">
      <xsl:call-template name="bzadmin-status-donut">
        <xsl:with-param name="label" select="'All classes'"/>
        <xsl:with-param name="all" select="$all"/>
        <xsl:with-param name="slices" as="element(slice)*">
          <xsl:for-each select="$bzadmin-status-classes">
            <xsl:variable name="i" select="position()"/>
            <slice code="{@code}xx" reason="{@label}" count="{$values[$i]}" key="status-{@code}xx"/>
          </xsl:for-each>
        </xsl:with-param>
      </xsl:call-template>
      <xsl:for-each select="$bzadmin-status-classes">
        <xsl:variable name="class" select="xs:integer(@code)"/>
        <xsl:variable name="codes" as="element(slice)*">
          <xsl:for-each select="$bzadmin-statuses[xs:integer(@code) idiv 100 = $class][@name = $counts/local-name()]">
            <xsl:sort select="sum($counts[local-name() = current()/@name])" order="descending"/>
            <xsl:sort select="@code"/>
            <xsl:variable name="count" select="sum($counts[local-name() = current()/@name])"/>
            <xsl:if test="$count gt 0"><slice code="{@code}" reason="{@reason}" count="{$count}"/></xsl:if>
          </xsl:for-each>
        </xsl:variable>
        <!-- At most six slices, as many as the shades: the sixth the other codes together -->
        <xsl:variable name="shown" select="if (count($codes) le 6) then $codes else $codes[position() le 5]"/>
        <xsl:call-template name="bzadmin-status-donut">
          <xsl:with-param name="label" select="concat(@code, 'xx ', @label)"/>
          <xsl:with-param name="class" select="concat('status-shades status-class-', @code, 'xx')"/>
          <xsl:with-param name="all" select="$all"/>
          <xsl:with-param name="slices" as="element(slice)*">
            <xsl:for-each select="$shown">
              <slice code="{@code}" reason="{@reason}" count="{@count}" key="shade-{position()}"/>
            </xsl:for-each>
            <xsl:if test="count($codes) gt count($shown)">
              <slice code="Other" reason="codes" count="{sum($codes[position() gt count($shown)]/@count)}" key="shade-6"/>
            </xsl:if>
          </xsl:with-param>
        </xsl:call-template>
      </xsl:for-each>
    </ul>
  </section>
</xsl:template>

<!--
  A donut of the status overview, with its calls in the hole, over its share of all the calls and the
  key of its slices with their counts, which is its accessible form.
-->
<xsl:template name="bzadmin-status-donut">
  <xsl:param name="label"  as="xs:string"/>
  <xsl:param name="class"  as="xs:string" select="''"/>
  <xsl:param name="all"    as="xs:double"/>
  <xsl:param name="slices" as="element(slice)*"/>
  <xsl:variable name="calls" select="sum($slices/@count)" as="xs:double"/>
  <li class="{normalize-space(concat('status-donut ', $class, if ($calls = 0) then ' is-empty' else ''))}">
    <donut-chart values="{string-join($slices/string(@count), ',')}" labels="{string-join($slices/concat(@code, ' ', @reason), ',')}"
                 center="{f:count($calls)}" center-label="{if ($calls = 1) then 'call' else 'calls'}" empty-ring="" aria-hidden="true"></donut-chart>
    <div class="status-donut-details">
      <h4><xsl:value-of select="$label"/></h4>
      <p><span class="visually-hidden"><xsl:value-of select="concat(f:count($calls), if ($calls = 1) then ' call' else ' calls')"/>, </span><xsl:value-of select="if ($all = 0) then 'No calls' else concat(f:status-share($calls, $all), ' of calls')"/></p>
      <xsl:if test="$calls gt 0">
        <ul class="status-donut-key">
          <xsl:for-each select="$slices[number(@count) gt 0]">
            <li><span class="status-key {@key}"></span><span class="status-donut-code"><xsl:value-of select="concat(@code, ' ', @reason)"/></span><xsl:text> </xsl:text><span class="status-donut-count"><xsl:value-of select="f:count(@count)"/></span></li>
          </xsl:for-each>
        </ul>
      </xsl:if>
    </div>
  </li>
</xsl:template>

<!--
  The statistics table in the status codes view: for each class, its common codes (`@always`), the
  other codes that a generator returned, and the total of the class, even when zero; then the calls. The codes are
  listed in `data-columns`, so that a refresh can tell whether the columns changed.
-->
<xsl:template match="statistics" mode="bzadmin-application-status-table">
  <xsl:param name="rows" as="element(statistic)*" select="statistic"/>
  <xsl:variable name="names" select="distinct-values($rows/status/@*/local-name())"/>
  <xsl:variable name="codes" select="$bzadmin-statuses[@always = 'true' or @name = $names]"/>
  <xsl:variable name="statistics" select="$rows"/>
  <table class="basic-table statistics-table is-panel" aria-label="Generator status codes" data-columns="{string-join(('status-codes', $codes/@code), ' ')}">
    <thead>
      <tr>
        <th></th>
        <xsl:for-each select="$bzadmin-status-classes">
          <xsl:variable name="class" select="xs:integer(@code)"/>
          <th colspan="{count($codes[xs:integer(@code) idiv 100 = $class]) + 1}" class="status-class"><xsl:value-of select="@label"/></th>
        </xsl:for-each>
        <th></th>
      </tr>
      <tr>
        <th>Generator</th>
        <xsl:for-each select="$bzadmin-status-classes">
          <xsl:variable name="class" select="xs:integer(@code)"/>
          <xsl:for-each select="$codes[xs:integer(@code) idiv 100 = $class]">
            <th class="status number"><abbr title="{@reason}"><xsl:value-of select="@code"/></abbr></th>
          </xsl:for-each>
          <th class="status total number"><abbr title="All {lower-case(@label)} codes"><xsl:value-of select="@code"/>xx</abbr></th>
        </xsl:for-each>
        <th class="calls number">Calls</th>
      </tr>
    </thead>
    <tfoot>
      <tr>
        <td></td>
        <xsl:for-each select="$bzadmin-status-classes">
          <xsl:variable name="class" select="xs:integer(@code)"/>
          <xsl:for-each select="$codes[xs:integer(@code) idiv 100 = $class]">
            <xsl:variable name="name" select="string(@name)"/>
            <xsl:variable name="total" select="sum($statistics/status/@*[local-name() = $name])"/>
            <td class="status{if ($total = 0) then ' muted' else if ($class = 5) then ' server_error' else ''}"><xsl:value-of select="f:count($total)"/></td>
          </xsl:for-each>
          <xsl:variable name="total" select="f:status-class-count($statistics/status/@*, $class)"/>
          <td class="status total{if ($total = 0) then ' muted' else if ($class = 5) then ' server_error' else ''}"><xsl:value-of select="f:count($total)"/></td>
        </xsl:for-each>
        <td class="calls"><xsl:value-of select="f:count(sum($statistics/@count))"/></td>
      </tr>
    </tfoot>
    <tbody>
      <xsl:for-each select="$rows">
        <xsl:sort select="f:generator-class(@generator)"/>
      <tr>
        <xsl:apply-templates select="." mode="bzadmin-application-statistic"/>
        <xsl:variable name="counts" select="status/@*"/>
        <xsl:for-each select="$bzadmin-status-classes">
          <xsl:variable name="class" select="xs:integer(@code)"/>
          <xsl:for-each select="$codes[xs:integer(@code) idiv 100 = $class]">
            <xsl:variable name="name" select="string(@name)"/>
            <xsl:variable name="count" select="sum($counts[local-name() = $name])"/>
            <td class="status{if ($class = 5 and $count > 0) then ' mark' else ''}"><xsl:value-of select="f:status-count($count)"/></td>
          </xsl:for-each>
          <xsl:variable name="total" select="f:status-class-count($counts, $class)"/>
          <td class="status total{if ($total = 0) then ' muted' else if ($class = 5) then ' mark' else ''}"><xsl:value-of select="f:count($total)"/></td>
        </xsl:for-each>
        <td class="calls{f:muted-zero(@count)}"><xsl:value-of select="f:count(@count)"/></td>
      </tr>
      </xsl:for-each>
    </tbody>
  </table>
</xsl:template>

<!--
  When the statistics started: at startup or when they were last reset; the date only if it is not
  today. Replaced when the statistics are refreshed (#statistics-since).
-->
<xsl:template match="@since" mode="bzadmin-application-since">
  <xsl:variable name="since" select="xs:dateTime(.)"/>
  <xsl:variable name="today" select="xs:date(adjust-dateTime-to-timezone(current-dateTime(), timezone-from-dateTime($since))) = xs:date($since)"/>
  <span id="statistics-since">Since <time datetime="{.}" title="{format-dateTime($since, '[D1] [MNn,*-3] [Y0001] at [H01]:[m01]:[s01] [Z]')}">
    <xsl:value-of select="format-dateTime($since, if ($today) then '[H01]:[m01]' else '[D1] [MNn,*-3] [H01]:[m01]')"/>
  </time></span>
</xsl:template>

<!--
  Returns the total time of the calls of a generator statistic in microseconds, for 'etag' or
  'process': the average times the calls when Berlioz does not report the total
-->
<xsl:function name="f:total-time" as="xs:double">
  <xsl:param name="statistic" as="element(statistic)"/>
  <xsl:param name="kind"      as="xs:string"/>
  <xsl:variable name="total" select="$statistic/@*[local-name() = concat('total-', $kind)]"/>
  <xsl:sequence select="if ($total) then number($total)
                        else number(($statistic/@*[local-name() = concat('avg-', $kind)], 0)[1]) * number($statistic/@count)"/>
</xsl:function>

<!--
  Returns the time of all the calls of a generator in microseconds: ETag and process
-->
<xsl:function name="f:generator-time" as="xs:double">
  <xsl:param name="statistic" as="element(statistic)"/>
  <xsl:sequence select="f:total-time($statistic, 'etag') + f:total-time($statistic, 'process')"/>
</xsl:function>

<!--
  Returns a share of the time of all the generators as a percentage with one decimal: '<0.1%' when
  it would round to zero, and a dash when no time was measured
-->
<xsl:function name="f:share-of-time" as="xs:string">
  <xsl:param name="time" as="xs:double"/>
  <xsl:param name="all"  as="xs:double"/>
  <xsl:sequence select="if ($all = 0) then '&#x2014;'
                        else if ($time gt 0 and $time div $all lt 0.0005) then '&lt;0.1%'
                        else format-number($time div $all, '0.0%')"/>
</xsl:function>

<!--
  Returns the share of the calls as a percentage with one decimal, empty without any call
-->
<xsl:function name="f:share-of-calls" as="xs:string?">
  <xsl:param name="count" as="xs:double"/>
  <xsl:param name="calls" as="xs:double"/>
  <xsl:sequence select="if ($calls = 0) then () else format-number($count div $calls, '0.0%')"/>
</xsl:function>

<!--
  Returns the status of a class (4 for 4xx) with the highest count, empty if there is none
-->
<xsl:function name="f:most-frequent-status" as="element(status)?">
  <xsl:param name="counts" as="attribute()*"/>
  <xsl:param name="class"  as="xs:integer"/>
  <xsl:variable name="statuses" select="$bzadmin-statuses[xs:integer(@code) idiv 100 = $class][@name = $counts/local-name()]"/>
  <xsl:variable name="totals" select="for $s in $statuses return sum($counts[local-name() = $s/@name])"/>
  <xsl:sequence select="if (empty($statuses)) then () else $statuses[index-of($totals, max($totals))[1]]"/>
</xsl:function>

<!--
  Returns the detail of the errors of a class: their share of the calls and their most frequent code
-->
<xsl:function name="f:errors-detail" as="xs:string?">
  <xsl:param name="counts" as="attribute()*"/>
  <xsl:param name="class"  as="xs:integer"/>
  <xsl:param name="calls"  as="xs:double"/>
  <xsl:variable name="share" select="f:share-of-calls(f:status-class-count($counts, $class), $calls)"/>
  <xsl:variable name="most" select="f:most-frequent-status($counts, $class)"/>
  <xsl:sequence select="if ($share) then concat($share, ' of calls', if ($most) then concat(', mostly ', $most/@code, ' ', $most/@reason) else '') else ()"/>
</xsl:function>

<!--
  The key metrics of the view, replaced with the table when the statistics are refreshed
  (#statistics-metrics); both start with the generator calls.

  Performance: the average time of all the calls (from the totals of the generators), the slowest
  generator and the generators slower than 100 ms on average (as marked in the table).

  Status codes: the client errors (4xx) and the server errors (5xx), with their share of the calls
  and their most frequent code, and the generators that returned errors (the highest error rate).
-->
<xsl:template match="statistics" mode="bzadmin-application-key-metrics">
  <xsl:variable name="view" select="f:application-view(root(.))"/>
  <xsl:variable name="counts" select="statistic/status/@*"/>
  <xsl:variable name="calls" select="sum(statistic/@count)"/>
  <xsl:variable name="errors" select="f:status-class-count($counts, 5)"/>
  <dl class="key-metrics" id="statistics-metrics">
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Generator calls'"/>
      <xsl:with-param name="value" select="f:count($calls)"/>
      <xsl:with-param name="detail" select="concat('by ', f:count(count(statistic)), ' generators')"/>
    </xsl:call-template>
    <xsl:choose>
      <xsl:when test="$view = 'status-codes'">
        <xsl:variable name="failing" select="statistic[f:status-class-count(status/@*, 4) + f:status-class-count(status/@*, 5) gt 0]"/>
        <xsl:variable name="rates" select="for $s in $failing return (f:status-class-count($s/status/@*, 4) + f:status-class-count($s/status/@*, 5)) div number($s/@count)"/>
        <xsl:variable name="worst" select="if (empty($failing)) then () else $failing[index-of($rates, max($rates))[1]]"/>
        <xsl:call-template name="bzadmin-key-metric">
          <xsl:with-param name="label" select="'Client errors'"/>
          <xsl:with-param name="value" select="f:count(f:status-class-count($counts, 4))"/>
          <xsl:with-param name="detail" select="f:errors-detail($counts, 4, $calls)"/>
        </xsl:call-template>
        <xsl:call-template name="bzadmin-key-metric">
          <xsl:with-param name="label" select="'Server errors'"/>
          <xsl:with-param name="value" select="f:count($errors)"/>
          <xsl:with-param name="detail" select="f:errors-detail($counts, 5, $calls)"/>
          <xsl:with-param name="warning" select="$errors gt 0"/>
        </xsl:call-template>
        <xsl:call-template name="bzadmin-key-metric">
          <xsl:with-param name="label" select="'Generators with errors'"/>
          <xsl:with-param name="value" select="f:count(count($failing))"/>
          <xsl:with-param name="detail" select="if ($worst) then concat('Highest rate: ', f:generator-label($worst/@generator), ' (', format-number(max($rates), '0.0%'), ')') else 'Client or server errors'"/>
        </xsl:call-template>
      </xsl:when>
      <xsl:otherwise>
        <xsl:variable name="slowest" select="(statistic[number(@avg-process) = max(../statistic/@avg-process/number())])[1]"/>
        <xsl:variable name="slow" select="statistic[number(@avg-process) gt 100000]"/>
        <xsl:variable name="process" select="sum(for $s in statistic return f:total-time($s, 'process'))"/>
        <xsl:variable name="etag" select="sum(for $s in statistic return f:total-time($s, 'etag'))"/>
        <xsl:call-template name="bzadmin-key-metric">
          <xsl:with-param name="label" select="'Average time'"/>
          <xsl:with-param name="value" select="if ($calls gt 0) then concat(format-number($process div $calls div 1000, '#,##0.0'), ' ms') else ()"/>
          <xsl:with-param name="zero-muted" select="false()"/>
          <xsl:with-param name="detail" select="if ($calls gt 0) then concat('Process per call; ETag ', format-number($etag div $calls div 1000, '#,##0.0'), ' ms') else ()"/>
        </xsl:call-template>
        <xsl:call-template name="bzadmin-key-metric">
          <xsl:with-param name="label" select="'Slowest generator'"/>
          <xsl:with-param name="value" select="if ($slowest) then concat(format-number(number($slowest/@avg-process) div 1000, '#,##0.0'), ' ms') else ()"/>
          <xsl:with-param name="zero-muted" select="false()"/>
          <xsl:with-param name="detail" select="if ($slowest) then concat('On average: ', f:generator-label($slowest/@generator)) else ()"/>
        </xsl:call-template>
        <xsl:call-template name="bzadmin-key-metric">
          <xsl:with-param name="label" select="'Slow generators'"/>
          <xsl:with-param name="value" select="f:count(count($slow))"/>
          <xsl:with-param name="detail" select="'Over 100 ms on average'"/>
          <xsl:with-param name="warning" select="exists($slow)"/>
        </xsl:call-template>
      </xsl:otherwise>
    </xsl:choose>
  </dl>
</xsl:template>

<!--
  Display the libraries in a table with their key properties, and the whole manifest of each one
  in a dialog; without any library, explain that only the JARs in /WEB-INF/lib/ are listed
-->
<xsl:template match="content[@name='libraries']" mode="bzadmin-application">
<section>
  <h2>Libraries <span class="count muted" title="{f:count(count(libraries/library))} libraries">(<xsl:value-of select="f:count(count(libraries/library))"/>)</span></h2>
  <xsl:choose>
    <xsl:when test="not(libraries/library)">
      <div class="callout">
        <p>No library was found in <code>/WEB-INF/lib/</code>. Only the JARs the servlet container lists
          in that folder are shown: libraries that the application loads from elsewhere, such as the
          container's own <code>lib</code> folder or a classpath set by an IDE or an embedded server,
          are not listed.</p>
      </div>
    </xsl:when>
    <xsl:otherwise>
  <div class="table-scroll" tabindex="0" role="group" aria-label="Libraries"><sortable-table>
  <table class="basic-table libraries-table is-panel" aria-label="Libraries">
    <thead>
      <tr>
        <th>Library</th>
        <th>Version</th>
        <th>Vendor</th>
        <th title="From the Bundle-License header of the manifest">Licence</th>
        <th data-sort="none">Manifest</th>
      </tr>
    </thead>
    <tbody>
      <xsl:for-each select="libraries/library">
        <xsl:sort select="lower-case(@file)"/>
        <tr>
          <td data-sort="{f:get-library-name(.)}">
            <xsl:value-of select="f:get-library-name(.)"/>
            <br/><small class="library-file"><xsl:value-of select="@file"/></small>
          </td>
          <td><xsl:sequence select="f:get-library-version(.)"/></td>
          <td><xsl:sequence select="f:get-library-vendor(.)"/></td>
          <td><xsl:sequence select="f:get-library-licence(.)"/></td>
          <td><button type="button" class="button hollow" commandfor="{f:library-dialog-id(.)}" command="show-modal" aria-label="Show manifest of {f:get-library-name(.)}"><svg-icon name="eye"/> Show</button></td>
        </tr>
      </xsl:for-each>
    </tbody>
  </table>
  </sortable-table></div>
  <xsl:apply-templates select="libraries/library" mode="bzadmin-library-dialog"/>
    </xsl:otherwise>
  </xsl:choose>
</section>
</xsl:template>

<!--
  The manifest of a library displayed in a dialog
-->
<xsl:template match="library" mode="bzadmin-library-dialog">
<xsl:call-template name="bzadmin-dialog">
  <xsl:with-param name="id" select="f:library-dialog-id(.)"/>
  <xsl:with-param name="class" select="'library-dialog'"/>
  <xsl:with-param name="title"><xsl:value-of select="f:get-library-name(.)"/><xsl:text> </xsl:text><xsl:sequence select="f:get-library-version(.)"/></xsl:with-param>
  <xsl:with-param name="body">
  <p><code><xsl:value-of select="@file"/></code></p>
  <xsl:choose>
    <xsl:when test="attribute">
      <div class="table-scroll" tabindex="0" role="group" aria-label="Manifest of {f:get-library-name(.)}"><table class="basic-table properties-table" aria-label="Manifest of {f:get-library-name(.)}">
        <thead>
          <tr>
            <th>Property</th>
            <th>Value</th>
          </tr>
        </thead>
        <tbody>
          <xsl:for-each select="attribute">
            <xsl:sort select="@name"/>
            <tr>
              <td><xsl:value-of select="@name"/></td>
              <td><xsl:sequence select="f:display-manifest-value(@value)"/></td>
            </tr>
          </xsl:for-each>
        </tbody>
      </table></div>
    </xsl:when>
    <xsl:otherwise><p>No manifest, or a manifest without main attributes.</p></xsl:otherwise>
  </xsl:choose>
  </xsl:with-param>
</xsl:call-template>
</xsl:template>

<!--
  @param lib A library element
  @return a dialog id unique in the page
-->
<xsl:function name="f:library-dialog-id" as="xs:string">
  <xsl:param name="lib" as="element(library)"/>
  <xsl:sequence select="concat('library-', generate-id($lib))"/>
</xsl:function>

<!--
  Returns the first value of the specified manifest headers of a library (names in lower case,
  as ListLibraries writes them)
  @param lib   the library object
  @param names the names of the manifest headers, in order of preference
  @return the value, or the empty sequence
-->
<xsl:function name="f:manifest-value" as="xs:string?">
  <xsl:param name="lib"   as="element(library)"/>
  <xsl:param name="names" as="xs:string*"/>
  <xsl:sequence select="(for $name in $names return $lib/attribute[@name = $name][string(@value)]/string(@value))[1]"/>
</xsl:function>

<!--
  Returns the name of the library from the filename or information in the manifest
  @param the library object
  @return the name or a double dash
-->
<xsl:function name="f:get-library-name">
  <xsl:param name="lib" as="element(library)"/>
  <xsl:value-of select="(f:manifest-value($lib, ('bundle-name', 'implementation-title', 'specification-title')), $lib/@name)[1]"/>
</xsl:function>

<!--
  Returns the version of the library from the filename or information in the manifest
  @param the library object
  @return the version or an en dash
-->
<xsl:function name="f:get-library-version">
  <xsl:param name="lib" as="element(library)"/>
  <xsl:variable name="version" select="(f:manifest-value($lib, ('bundle-version', 'implementation-version', 'specification-version')), $lib/@version, '&#x2013;')[1]"/>
  <xsl:choose>
    <xsl:when test="contains($version, ' ')"><abbr title="{$version}"><xsl:value-of select="substring-before($version, ' ')"/></abbr></xsl:when>
    <xsl:otherwise><xsl:value-of select="$version"/></xsl:otherwise>
  </xsl:choose>
</xsl:function>

<!--
  Returns the vendor of the library from its manifest; when the manifest has no vendor, the
  namespace of its module name (muted, with an explanation in its title).
  @param the library object
  @return the vendor, the namespace or an en dash
-->
<xsl:function name="f:get-library-vendor" as="item()*">
  <xsl:param name="lib" as="element(library)"/>
  <xsl:variable name="vendor" select="f:manifest-value($lib, ('bundle-vendor', 'implementation-vendor', 'specification-vendor'))"/>
  <xsl:variable name="namespace" select="f:module-namespace(f:manifest-value($lib, ('automatic-module-name', 'bundle-symbolicname')))"/>
  <xsl:choose>
    <xsl:when test="$vendor"><xsl:value-of select="$vendor"/></xsl:when>
    <xsl:when test="$namespace"><span class="muted" title="No vendor in the manifest: namespace of the module name"><xsl:value-of select="$namespace"/></span></xsl:when>
    <xsl:otherwise>&#x2013;</xsl:otherwise>
  </xsl:choose>
</xsl:function>

<!--
  Returns the namespace of a module or bundle name as a domain, e.g. 'checkerframework.org' for
  'org.checkerframework.checker.qual', or 'github.com/benmanes' for 'com.github.benmanes.caffeine'
  @param name the module name, in reverse domain notation
  @return the namespace, or the empty sequence for a name that is not in reverse domain notation
-->
<xsl:function name="f:module-namespace" as="xs:string?">
  <xsl:param name="name" as="xs:string?"/>
  <xsl:variable name="parts" select="tokenize($name, '\.')"/>
  <xsl:sequence select="
         if (count($parts) lt 3 or not($parts[1] = ('com', 'org', 'net', 'io', 'dev', 'edu', 'gov'))) then ()
    else if ($parts[2] = ('github', 'gitlab', 'bitbucket')) then concat($parts[2], '.', $parts[1], '/', $parts[3])
    else concat($parts[2], '.', $parts[1])"/>
</xsl:function>

<!--
  Returns the licence of the library from the Bundle-License header of its manifest: a short name
  for the common licences, the host of a link otherwise, with the whole header in its title.
  @param the library object
  @return the licence or an en dash
-->
<xsl:function name="f:get-library-licence" as="item()*">
  <xsl:param name="lib" as="element(library)"/>
  <xsl:variable name="value" select="f:manifest-value($lib, 'bundle-license')"/>
  <xsl:variable name="v" select="lower-case($value)"/>
  <xsl:variable name="label" select="
         if (not($value)) then ()
    else if (matches($v, 'cddl') and matches($v, 'gpl')) then 'CDDL + GPL'
    else if (matches($v, 'cddl')) then 'CDDL'
    else if (matches($v, 'apache')) then 'Apache-2.0'
    else if (matches($v, '(^|[^a-z])mit([^a-z]|$)')) then 'MIT'
    else if (matches($v, 'epl-?2|eclipse public license,? (v|version )?2')) then 'EPL-2.0'
    else if (matches($v, 'epl|eclipse public license')) then 'EPL-1.0'
    else if (matches($v, 'lgpl')) then 'LGPL'
    else if (matches($v, 'mpl|mozilla')) then 'MPL-2.0'
    else if (matches($v, 'bsd')) then 'BSD'
    else ()"/>
  <xsl:variable name="link" select="(tokenize($value, '[\s,;=&quot;]+')[matches(., '^https?://')])[1]"/>
  <xsl:choose>
    <xsl:when test="not($value)">&#x2013;</xsl:when>
    <xsl:when test="$label"><abbr title="{$value}"><xsl:value-of select="$label"/></abbr></xsl:when>
    <xsl:when test="$link"><a href="{$link}" target="_new" title="{$value}"><xsl:value-of select="replace($link, '^https?://([^/]+).*$', '$1')"/></a></xsl:when>
    <xsl:when test="string-length($value) gt 30"><abbr title="{$value}"><xsl:value-of select="substring($value, 1, 30)"/>&#x2026;</abbr></xsl:when>
    <xsl:otherwise><xsl:value-of select="$value"/></xsl:otherwise>
  </xsl:choose>
</xsl:function>

<!--
  Display the value of a manifest property handling long values, splitting at commas and semi-colons and
  recognising links
  @param value
  @return processed value
-->
<xsl:function name="f:display-manifest-value">
  <xsl:param name="value"/>
  <xsl:analyze-string select="$value" regex=",|;|\s">
    <xsl:matching-substring>
      <xsl:value-of select="."/><xsl:text> </xsl:text>
    </xsl:matching-substring>
    <xsl:non-matching-substring>
      <xsl:choose>
        <xsl:when test="starts-with(., 'http://') or starts-with(., 'https://')">
          <a href="{.}" target="_new"><xsl:value-of select="."/></a>
        </xsl:when>
        <xsl:when test="string-length(.) gt 80"><xsl:value-of select="substring(.,1,80)"/>&#x2026;</xsl:when>
        <xsl:otherwise>
          <xsl:value-of select="."/>
        </xsl:otherwise>
      </xsl:choose>
    </xsl:non-matching-substring>
  </xsl:analyze-string>
</xsl:function>

<!--
  The security checks (docs/design/security.md): key metrics, then a table for each category, with
  for each check its result, a short finding, what to do when it needs attention or to be verified,
  and where it is set; why it matters is in the popover of its name. No score.
-->
<xsl:template match="content[@name='security']" mode="bzadmin-application">
<xsl:for-each select="security-review">
<xsl:variable name="security" select="."/>
<section id="security" class="security-review">
  <h2>Security <button type="button" class="info-button link-button" popovertarget="security-info" aria-label="About the security checks"><svg-icon name="info-circle"/></button></h2>
  <p id="security-info" class="info-popover" popover="">Checks of what this application can observe of its own deployment, to encourage good practice.
    They do not establish that the application is secure, and some settings can only be verified on the host. Opening this view changes nothing.</p>
  <xsl:apply-templates select="." mode="bzadmin-security-key-metrics"/>
  <!-- The environment hint, only when it needs action: the key metric shows it otherwise -->
  <xsl:choose>
    <xsl:when test="@environment-source = 'invalid'">
      <div class="alert callout security-environment" role="alert">
        <p><svg-icon name="warning"/> <code>berlioz.admin.environment</code> is not <code>development</code> or <code>production</code>: treated as not set.</p>
      </div>
    </xsl:when>
    <xsl:when test="@environment = 'development'">
      <div class="warning callout security-environment">
        <p><svg-icon name="lightbulb"/> Development hint: diagnostic and local settings are shown as expected. Change it if this host is not used for development.</p>
      </div>
    </xsl:when>
    <xsl:when test="not(@environment)">
      <div class="info callout security-environment">
        <p>No environment hint: development-only settings are marked Verify. Set <code>berlioz.admin.environment</code> to <code>production</code> or <code>development</code>.</p>
      </div>
    </xsl:when>
  </xsl:choose>
  <div class="panel security-controls">
    <label class="security-filter"><input type="checkbox" role="switch" id="security-action-only"/> Only what needs attention or to be verified</label>
    <dl class="security-results" aria-label="Results">
      <div><dt><span class="tag warning">Attention</span></dt><dd>Should change</dd></div>
      <div><dt><span class="tag verify">Verify</span></dt><dd>Check on the host</dd></div>
      <div><dt><span class="tag">Observed</span></dt><dd>As expected</dd></div>
    </dl>
  </div>
  <xsl:for-each select="$security-categories/category">
    <xsl:variable name="category" select="."/>
    <section id="security-category-{@name}" class="security-category">
      <h3><xsl:value-of select="@title"/></h3>
      <div class="table-scroll" tabindex="0" role="group" aria-label="{@title}">
      <table class="basic-table security-checks is-panel" aria-label="Security checks: {@title}">
        <thead><tr><th scope="col">Check</th><th scope="col">Result</th><th scope="col">Finding</th><th scope="col">Where</th></tr></thead>
        <tbody>
          <xsl:for-each select="check">
            <xsl:variable name="definition" select="."/>
            <xsl:variable name="id" select="string(@id)"/>
            <xsl:variable name="check" select="$security/check[@id = $id]"/>
            <xsl:variable name="result" select="string(($check/@result, 'unavailable')[1])"/>
            <tr id="security-{$id}" data-result="{$result}">
              <th scope="row">
                <xsl:value-of select="@label"/>
                <xsl:text> </xsl:text>
                <button type="button" class="info-button link-button" popovertarget="security-info-{$id}" aria-label="Why {@label} matters"><svg-icon name="info-circle"/></button>
                <p id="security-info-{$id}" class="info-popover" popover=""><xsl:copy-of select="why/node()"/></p>
              </th>
              <td>
                <xsl:choose>
                  <xsl:when test="$result = 'attention'"><span class="tag warning">Attention</span></xsl:when>
                  <xsl:when test="$result = 'verify'"><span class="tag verify">Verify</span></xsl:when>
                  <xsl:when test="$check"><span class="tag">Observed</span></xsl:when>
                  <xsl:otherwise><xsl:sequence select="f:not-available()"/></xsl:otherwise>
                </xsl:choose>
              </td>
              <td>
                <xsl:choose>
                  <xsl:when test="$check">
                    <p><xsl:apply-templates select="$check" mode="bzadmin-security"/></p>
                    <xsl:if test="$result = ('attention', 'verify')">
                      <details class="security-fix">
                        <xsl:if test="$result = 'attention'"><xsl:attribute name="open" select="'open'"/></xsl:if>
                        <summary><xsl:value-of select="if ($result = 'attention') then 'How to fix' else 'What to check'"/></summary>
                        <xsl:apply-templates select="$check" mode="bzadmin-security-fix"/>
                      </details>
                    </xsl:if>
                  </xsl:when>
                  <xsl:when test="$id = 'admin-filter-coverage' and $security/check[@id = 'admin-filter']/@declared = 'false'">
                    <p class="muted">Not applicable: AdminFilter is not declared.</p>
                  </xsl:when>
                  <xsl:when test="$category/@name = 'logging' and not($security/check[@id = 'log-retention'])">
                    <p class="muted">Not available: needs logback 1.5 or later.</p>
                  </xsl:when>
                  <xsl:otherwise><p class="muted">Not available: the container does not report it.</p></xsl:otherwise>
                </xsl:choose>
              </td>
              <td class="security-where">
                <xsl:choose>
                  <xsl:when test="$check"><xsl:apply-templates select="$check" mode="bzadmin-security-where"/></xsl:when>
                  <xsl:otherwise><xsl:copy-of select="location/node()"/></xsl:otherwise>
                </xsl:choose>
                <xsl:if test="@link">
                  <br/>
                  <xsl:choose>
                    <xsl:when test="@link = 'logging'"><a href="{f:to-path('/bzadmin/logs')}?view=config">Logs configuration</a></xsl:when>
                    <xsl:otherwise><a href="{f:to-path('/bzadmin/config')}{if (@link = 'login') then '?view=login' else ''}"><xsl:value-of select="if (@link = 'login') then 'Login view' else 'Config'"/></a></xsl:otherwise>
                  </xsl:choose>
                </xsl:if>
              </td>
            </tr>
          </xsl:for-each>
        </tbody>
      </table>
      </div>
    </section>
  </xsl:for-each>
  <xsl:call-template name="bzadmin-security-outside"/>
</section>
</xsl:for-each>
</xsl:template>

<!--
  The key metrics of the security checks: the checks that need attention and those to verify on the
  host, then the environment hint and the fallback login. The counts are of what to act on: there is
  no count of observed checks, no total and no tick, so that they do not read as a score.
-->
<xsl:template match="security-review" mode="bzadmin-security-key-metrics">
  <xsl:variable name="attention" select="check[@result = 'attention']"/>
  <xsl:variable name="verify" select="check[@result = 'verify']"/>
  <xsl:variable name="environment" select="check[@id = 'environment']"/>
  <xsl:variable name="login" select="check[@id = 'fallback-login']"/>
  <dl class="key-metrics" id="security-metrics">
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Attention'"/>
      <xsl:with-param name="value" select="f:count(count($attention))"/>
      <xsl:with-param name="detail" select="if ($attention) then string-join(for $c in $attention return f:security-label($c/@id), ', ')
        else 'No setting to change for the environment shown'"/>
      <xsl:with-param name="warning" select="exists($attention)"/>
    </xsl:call-template>
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'To verify'"/>
      <xsl:with-param name="value" select="f:count(count($verify))"/>
      <xsl:with-param name="zero-muted" select="false()"/>
      <xsl:with-param name="detail" select="'The application cannot establish these: check them on the host'"/>
    </xsl:call-template>
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Environment hint'"/>
      <xsl:with-param name="value" select="if ($environment/@value = 'production') then 'Production'
        else if ($environment/@value = 'development') then 'Development'
        else if ($environment/@source = 'invalid') then 'Invalid' else 'Not set'"/>
      <xsl:with-param name="zero-muted" select="false()"/>
      <xsl:with-param name="detail" select="if ($environment/@source = 'invalid') then 'Treated as not set'
        else if ($environment/@value) then 'berlioz.admin.environment' else 'Development settings are marked Verify'"/>
      <xsl:with-param name="warning" select="$environment/@result = 'attention'"/>
    </xsl:call-template>
    <xsl:call-template name="bzadmin-key-metric">
      <xsl:with-param name="label" select="'Fallback login'"/>
      <xsl:with-param name="value" select="if ($login/@password = 'hash') then 'Password hash'
        else if ($login/@password = 'plain') then 'Plain password'
        else if ($login/@password = 'invalid') then 'Invalid hash'
        else if ($login/@password = 'incomplete') then 'Incomplete'
        else if ($login) then 'Not configured' else ()"/>
      <xsl:with-param name="zero-muted" select="false()"/>
      <xsl:with-param name="detail" select="if (check[@id = 'local-proxy']/@active = 'true') then 'Accepts a local proxy over HTTP' else ()"/>
      <xsl:with-param name="warning" select="$login/@result = 'attention' or check[@id = 'local-proxy']/@result = 'attention'"/>
    </xsl:call-template>
  </dl>
</xsl:template>

<!--
  The categories and checks of the view, in order: the label of each check, why it matters (the
  popover of its name, the same guidance as docs/guides/security.md, so that the view is
  self-contained), where it is set, and the admin view where it can be seen or changed, if any.
  A check that the output does not have is shown as not available.
-->
<xsl:variable name="security-categories">
  <category name="admin" title="Admin access">
    <check id="environment" label="Environment hint" link="config">
      <why>Tells this view which settings to expect: with <code>production</code>, settings meant for development need attention; with <code>development</code>, they are shown as expected; without a hint, they are marked Verify. Set it in the configuration of each mode. It changes this view only: not permissions, the access ceiling or any operation. It is never inferred from the mode or the host name, so set it where it is true.</why>
      <location><code>berlioz.admin.environment</code></location>
    </check>
    <check id="access-ceiling" label="Access ceiling" link="config">
      <why>Limits what the host grants in this mode, whatever the permissions: <code>view</code> keeps the admin pages read-only, <code>off</code> denies them.</why>
      <location><code>berlioz.admin.access</code></location>
    </check>
    <check id="berlioz-mapping" label="Berlioz mapping">
      <why>The admin pages and their operations need Berlioz to be mapped to <code>*.html</code> and <code>*.xml</code>, or to <code>/html/*</code> and <code>/xml/*</code>.</why>
      <location><code>web.xml</code> servlet mappings</location>
    </check>
    <check id="admin-filter" label="AdminFilter">
      <why><code>AdminFilter</code> grants the admin permissions to the users the host authenticates: without it, the admin services are denied.</why>
      <location><code>web.xml</code> filter</location>
    </check>
    <check id="admin-filter-coverage" label="AdminFilter coverage">
      <why>Every root of the admin services that Berlioz serves must go through <code>AdminFilter</code>: those it does not cover are denied.</why>
      <location><code>web.xml</code> filter mapping</location>
    </check>
    <check id="admin-filter-order" label="AdminFilter order">
      <why><code>AdminFilter</code> needs the user that the host's authentication establishes, so it must run after it, for every dispatch that reaches the admin services. The Servlet API does not tell the application the order of filters or their dispatcher types.</why>
      <location><code>web.xml</code> filter mapping</location>
    </check>
    <check id="fallback-login" label="Fallback login" link="login">
      <why>The fallback login lets a user name and password from the configuration open the admin pages. A plain password can be read by anyone who can read the configuration; a hash does not reveal it.</why>
      <location><code>berlioz.admin.password</code></location>
    </check>
    <check id="local-proxy" label="Local proxy" link="config">
      <why>With a plain password, <code>berlioz.admin.local-proxy</code> lets the fallback login work over plain HTTP through a proxy on the same machine, for local development. Elsewhere, the password would cross the network unencrypted.</why>
      <location><code>berlioz.admin.local-proxy</code></location>
    </check>
  </category>
  <category name="berlioz" title="Berlioz configuration">
    <check id="configuration-load" label="Configuration load" link="config">
      <why>When the global configuration fails to load, Berlioz keeps the last valid settings (a reload) or uses its defaults (at startup), so the security settings in effect may not be the ones in the file.</why>
      <location>Global configuration</location>
    </check>
    <check id="control-network" label="Control network" link="config">
      <why>Lets requests from a network position use Berlioz control parameters (<code>berlioz-reload</code>, <code>berlioz-profile</code>) without a key. Behind a proxy on the same machine, every request comes from loopback, so <code>loopback</code> opens them to everyone.</why>
      <location><code>berlioz.control.network</code></location>
    </check>
    <check id="control-key" label="Control key" link="config">
      <why>Accepts control parameters on any URL with <code>Authorization: Berlioz &lt;key&gt;</code>: anyone who has the key can reload the application. This view only says whether one is set.</why>
      <location><code>berlioz.control.key</code></location>
    </check>
    <check id="error-detail" label="Error detail" link="config">
      <why><code>full</code> puts exception details in error responses, which tell an attacker about the code, its libraries and its files.</why>
      <location><code>berlioz.errors.detail</code></location>
    </check>
    <check id="profiling" label="Profiling" link="config">
      <why>Records the time of each generator and transformation, for development: a cost on every request, and timings in responses.</why>
      <location><code>berlioz.profile</code></location>
    </check>
  </category>
  <category name="logging" title="Logging">
    <check id="log-retention" label="Log retention" link="logging">
      <why>Log files without a limit fill the disk, which can stop the application and lose later events; a client that causes many errors can make them grow faster. They also keep personal data, such as addresses and user names, longer than needed. <code>maxHistory</code> limits the age of the archives, not their size: only <code>totalSizeCap</code> does, and logback ignores it without <code>maxHistory</code>.</why>
      <location>logback configuration</location>
    </check>
    <check id="log-location" label="Log location" link="logging">
      <why>The container can serve the files of the web application to anyone, except those in <code>WEB-INF</code> and <code>META-INF</code>. Log files show addresses, user names, paths and the details of errors.</why>
      <location>logback configuration</location>
    </check>
    <check id="audit-log" label="Audit log" link="logging">
      <why>The logger <code>org.pageseeder.bzadmin.audit</code> records who did what in the admin pages: operations at <code>INFO</code>, refused operations and failed logins at <code>WARN</code>. A higher level, or no appender, loses them without any error.</why>
      <location>logback configuration</location>
    </check>
    <check id="log-level" label="Log level" link="logging">
      <why>At <code>DEBUG</code> or <code>TRACE</code>, libraries can log what they process, such as request headers, parameters, queries and tokens, and the log files grow much faster. This is the level of the root logger: other loggers can have their own.</why>
      <location>logback configuration</location>
    </check>
    <check id="request-log-retention" label="Request log retention">
      <why>The container's request log records the address, user name and URL of every request. Kept without limit, it fills the disk and keeps personal data longer than needed. It is set in the container's own configuration, which the application cannot read.</why>
      <location>Container configuration</location>
    </check>
  </category>
  <category name="session" title="Sessions">
    <check id="session-tracking" label="Tracking mode">
      <why>Session IDs in URLs (URL rewriting) leak through logs, browser history and the <code>Referer</code> header: anyone who sees one can take over the session.</why>
      <location><code>&lt;tracking-mode&gt;</code> in <code>web.xml</code></location>
    </check>
    <check id="session-cookie-secure" label="Cookie Secure">
      <why>A session cookie without <code>Secure</code> can be sent over plain HTTP, where it can be read on the network.</why>
      <location><code>&lt;cookie-config&gt;</code> in <code>web.xml</code></location>
    </check>
    <check id="session-cookie-http-only" label="Cookie HttpOnly">
      <why>A session cookie without <code>HttpOnly</code> can be read by scripts, so an injected script can steal the session.</why>
      <location><code>&lt;cookie-config&gt;</code> in <code>web.xml</code></location>
    </check>
    <check id="session-cookie-prefix" label="Cookie name prefix">
      <why>Browsers only accept a cookie named with <code>__Host-</code> when it is <code>Secure</code>, without a domain and for the path <code>/</code>, so another site or subdomain cannot set it; <code>__Secure-</code> only requires <code>Secure</code>. Optional: no prefix is not a problem.</why>
      <location><code>&lt;cookie-config&gt;</code> in <code>web.xml</code></location>
    </check>
    <check id="session-timeout" label="Timeout">
      <why>How long a session lasts without a request: the longer, the longer a stolen or forgotten session can be used. No value is recommended: choose one for the application's users and risks.</why>
      <location><code>&lt;session-timeout&gt;</code> in <code>web.xml</code></location>
    </check>
  </category>
  <category name="container" title="Container">
    <check id="jsp-servlet" label="JSP servlet">
      <why>The container's default descriptor usually registers a JSP engine mapped to <code>*.jsp</code>. Many Berlioz applications use no JSP, and an unused engine compiles and runs any <code>.jsp</code> file that reaches the web application. Without a mapping, the default servlet serves the source of a JSP file instead. Berlioz Kickstart 0.14.8 maps the JSP extensions to a servlet that answers 404.</why>
      <location>Container's default descriptor, <code>web.xml</code></location>
    </check>
    <check id="directory-listing" label="Directory listings">
      <why>The container's default servlet can list the files of a folder that has no welcome file, which shows files that were not meant to be found. No Berlioz application needs it, and the setting is shared by every mode.</why>
      <location>Default servlet</location>
    </check>
    <check id="default-servlet-writes" label="Default servlet writes">
      <why>A default servlet that accepts <code>PUT</code> and <code>DELETE</code> lets anyone write into the web application, including JSP files that then run.</why>
      <location>Default servlet</location>
    </check>
    <check id="server-header" label="Server header">
      <why>A <code>Server</code> header with the container's name and version tells an attacker which known vulnerabilities to try. It is set in the container's own configuration, which the application cannot read.</why>
      <location>Container configuration</location>
    </check>
    <check id="error-pages" label="Error pages">
      <why>The container's own error pages, for errors that do not reach the application, can show its version, server information or stack traces. They are set in the container's own configuration, which the application cannot read.</why>
      <location>Container configuration</location>
    </check>
  </category>
  <category name="transport" title="Network and transport">
    <check id="request-https" label="This request">
      <why>Whether this admin request reached the container over HTTPS, as the container sees it, after any forwarded headers it applies. Behind a proxy that terminates HTTPS and does not forward the scheme, it reads as plain HTTP.</why>
      <location>Proxy or connector</location>
    </check>
    <check id="client-address" label="Client address">
      <why>Whether the container applies the client address that a proxy forwards (<code>X-Forwarded-For</code> or <code>Forwarded</code>), as seen on this admin request. Otherwise every request comes from the proxy: the fallback login limits all clients together, and the audit log and the request log show the proxy's address.</why>
      <location>Connector or valve</location>
    </check>
    <check id="https-everywhere" label="HTTPS and HSTS">
      <why>Over plain HTTP, passwords, session cookies and pages can be read and changed on the network. HSTS tells browsers to never use plain HTTP for the site. The application cannot see what is in front of it.</why>
      <location>Proxy</location>
    </check>
    <check id="proxy-restrictions" label="Proxy restrictions">
      <why>Restricting <code>/bzadmin</code> and Berlioz control parameters at the proxy keeps them away from the internet, whatever the application's own checks.</why>
      <location>Proxy</location>
    </check>
    <check id="direct-access" label="Direct access">
      <why>If the container can be reached without the proxy, every restriction, header and HTTPS that the proxy adds can be bypassed.</why>
      <location>Network, firewall</location>
    </check>
  </category>
</xsl:variable>

<!-- The label of a security check -->
<xsl:function name="f:security-label" as="xs:string">
  <xsl:param name="id" as="xs:string"/>
  <xsl:sequence select="string(($security-categories/category/check[@id = $id]/@label, $id)[1])"/>
</xsl:function>

<!-- Where a check is set: from the categories, unless it depends on the facts -->
<xsl:template match="check" mode="bzadmin-security-where">
  <xsl:variable name="id" select="@id"/>
  <xsl:copy-of select="$security-categories/category/check[@id = $id]/location/node()"/>
</xsl:template>

<xsl:template match="check[@id = ('directory-listing', 'default-servlet-writes')]" mode="bzadmin-security-where">
  <xsl:choose>
    <xsl:when test="@servlet = 'jetty' and @id = 'directory-listing'"><code>web.xml</code> context parameter</xsl:when>
    <xsl:when test="@servlet = 'tomcat'">Tomcat's <code>conf/web.xml</code></xsl:when>
    <xsl:otherwise>Default servlet</xsl:otherwise>
  </xsl:choose>
</xsl:template>

<xsl:template match="check[@id = ('request-log-retention', 'server-header', 'error-pages')]" mode="bzadmin-security-where">
  <xsl:choose>
    <xsl:when test="@container = 'jetty'"><code>jetty.xml</code></xsl:when>
    <xsl:when test="@container = 'tomcat'"><code>server.xml</code></xsl:when>
    <xsl:otherwise>Container configuration</xsl:otherwise>
  </xsl:choose>
</xsl:template>

<!-- The findings: a short fact for each check -->

<xsl:template match="check[@id = 'environment']" mode="bzadmin-security">
  <xsl:choose>
    <xsl:when test="@value"><code><xsl:value-of select="@value"/></code></xsl:when>
    <xsl:when test="@source = 'invalid'">Not a recognized value: treated as not set</xsl:when>
    <xsl:otherwise>Not set</xsl:otherwise>
  </xsl:choose>
</xsl:template>

<xsl:template match="check[@id = 'access-ceiling']" mode="bzadmin-security">
  <code><xsl:value-of select="@ceiling"/></code><xsl:if test="@source = 'default'"> (default)</xsl:if>
  <xsl:if test="@ceiling = 'view'">: operations are disabled in this mode</xsl:if>
</xsl:template>

<xsl:template match="check[@id = 'berlioz-mapping']" mode="bzadmin-security">
  <xsl:choose>
    <xsl:when test="@value = 'extension'">By extension (<code>*.html</code><xsl:if test="not(@servlet-problem = 'true')">, <code>*.xml</code></xsl:if>)<xsl:if test="@servlet-problem = 'true'">, without <code>*.xml</code></xsl:if></xsl:when>
    <xsl:when test="@value = 'prefix'">By prefix (<code>/html/*</code><xsl:if test="not(@servlet-problem = 'true')">, <code>/xml/*</code></xsl:if>)<xsl:if test="@servlet-problem = 'true'">, without <code>/xml/*</code></xsl:if></xsl:when>
    <xsl:otherwise>Neither by extension nor by prefix</xsl:otherwise>
  </xsl:choose>
</xsl:template>

<xsl:template match="check[@id = 'admin-filter']" mode="bzadmin-security">
  <xsl:value-of select="if (@declared = 'true') then 'Declared' else 'Not declared: the admin services are denied'"/>
</xsl:template>

<xsl:template match="check[@id = 'admin-filter-coverage']" mode="bzadmin-security">
  <xsl:choose>
    <xsl:when test="@uncovered">Does not cover <xsl:value-of select="string-join(for $r in tokenize(@uncovered, ' ') return concat($r, '*'), ', ')"/>: those admin services are denied</xsl:when>
    <xsl:when test="@by-servlet-name = 'true'">Mapped to the Berlioz servlets by name</xsl:when>
    <xsl:otherwise>Covers every admin service</xsl:otherwise>
  </xsl:choose>
</xsl:template>

<xsl:template match="check[@id = 'admin-filter-order']" mode="bzadmin-security">
  <xsl:text>Cannot be read by the application</xsl:text>
</xsl:template>

<xsl:template match="check[@id = 'fallback-login']" mode="bzadmin-security">
  <xsl:choose>
    <xsl:when test="@password = 'hash'">Password hash</xsl:when>
    <xsl:when test="@password = 'plain'">Plain password, not a hash</xsl:when>
    <xsl:when test="@password = 'invalid'">Not a valid hash: the fallback login denies access</xsl:when>
    <xsl:when test="@password = 'incomplete'">Incomplete: the fallback login is not used</xsl:when>
    <xsl:otherwise>Not configured</xsl:otherwise>
  </xsl:choose>
</xsl:template>

<xsl:template match="check[@id = 'local-proxy']" mode="bzadmin-security">
  <xsl:value-of select="if (@active = 'true') then 'Active: accepts plain HTTP through a proxy on this machine' else 'Not active'"/>
</xsl:template>

<xsl:template match="check[@id = 'configuration-load']" mode="bzadmin-security">
  <xsl:choose>
    <xsl:when test="@status = 'reload-failed'">The last reload failed: Berlioz keeps the last valid settings</xsl:when>
    <xsl:when test="@status = 'startup-failed'">Failed at startup: Berlioz uses its defaults</xsl:when>
    <xsl:when test="@status = 'pending'">Not loaded yet</xsl:when>
    <xsl:otherwise>Loaded</xsl:otherwise>
  </xsl:choose>
</xsl:template>

<xsl:template match="check[@id = 'control-network']" mode="bzadmin-security">
  <code><xsl:value-of select="@value"/></code>
  <xsl:choose>
    <xsl:when test="@value = 'off'">: no control parameter without a key</xsl:when>
    <xsl:when test="@value = 'loopback'">: control parameters from this machine without a key</xsl:when>
    <xsl:otherwise>: control parameters from this machine and private networks without a key</xsl:otherwise>
  </xsl:choose>
</xsl:template>

<xsl:template match="check[@id = 'control-key']" mode="bzadmin-security">
  <xsl:value-of select="if (@configured = 'true') then 'Configured' else 'Not configured'"/>
</xsl:template>

<xsl:template match="check[@id = 'error-detail']" mode="bzadmin-security">
  <code><xsl:value-of select="@value"/></code><xsl:if test="@value = 'full'">: error responses include exception details</xsl:if>
</xsl:template>

<xsl:template match="check[@id = 'profiling']" mode="bzadmin-security">
  <xsl:value-of select="if (@enabled = 'true') then 'On' else 'Off'"/>
</xsl:template>

<xsl:template match="check[@id = 'log-retention']" mode="bzadmin-security">
  <xsl:variable name="findings" select="(
    if (@never-rolled != '0') then concat(f:appenders(@never-rolled), ' never rolled') else (),
    if (@never-deleted != '0') then concat(f:appenders(@never-deleted), ' with archives never deleted') else (),
    if (@time-limited != '0') then concat(f:appenders(@time-limited), ' limited by age, with a total size the application cannot see') else (),
    if (@size-limited != '0') then concat(f:appenders(@size-limited), ' limited by size') else (),
    if (@unknown != '0') then concat(f:appenders(@unknown), ' with unknown limits') else ())"/>
  <xsl:value-of select="if (exists($findings)) then string-join($findings, '; ') else 'No file appender'"/>
</xsl:template>

<xsl:template match="check[@id = 'log-location']" mode="bzadmin-security">
  <xsl:choose>
    <xsl:when test="@exposed != '0'"><xsl:value-of select="f:appenders(@exposed)"/> with files in the web application, outside <code>WEB-INF</code></xsl:when>
    <xsl:when test="@unknown != '0'">Unknown for <xsl:value-of select="f:appenders(@unknown)"/></xsl:when>
    <xsl:otherwise>No log file where the container can serve it</xsl:otherwise>
  </xsl:choose>
</xsl:template>

<xsl:template match="check[@id = 'audit-log']" mode="bzadmin-security">
  <xsl:choose>
    <xsl:when test="@output = 'false'">Not written: no appender that writes receives it</xsl:when>
    <xsl:when test="@records = 'none'">Not recorded: its level is <code><xsl:value-of select="@level"/></code></xsl:when>
    <xsl:when test="@records = 'refused'">Records refused operations and failed logins only: its level is <code><xsl:value-of select="@level"/></code></xsl:when>
    <xsl:otherwise>Records every operation and failed login</xsl:otherwise>
  </xsl:choose>
</xsl:template>

<xsl:template match="check[@id = 'log-level']" mode="bzadmin-security">
  <code><xsl:value-of select="@level"/></code> for the root logger
</xsl:template>

<!-- A number of appenders, from a fact of a logging check -->
<xsl:function name="f:appenders" as="xs:string">
  <xsl:param name="count" as="xs:string"/>
  <xsl:sequence select="concat($count, if ($count = '1') then ' appender' else ' appenders')"/>
</xsl:function>

<xsl:template match="check[@id = 'session-tracking']" mode="bzadmin-security">
  <xsl:value-of select="if (normalize-space(@modes) = '') then 'No mode' else string-join(for $m in tokenize(@modes, ' ') return if ($m = 'URL') then 'URL rewriting' else if ($m = 'COOKIE') then 'Cookie' else $m, ', ')"/>
</xsl:template>

<xsl:template match="check[@id = ('session-cookie-secure', 'session-cookie-http-only')]" mode="bzadmin-security">
  <xsl:value-of select="if (@configured = 'true') then 'Configured' else 'Not configured in the application'"/>
</xsl:template>

<xsl:template match="check[@id = 'session-cookie-prefix']" mode="bzadmin-security">
  <xsl:choose>
    <xsl:when test="@name"><code><xsl:value-of select="@name"/></code></xsl:when>
    <xsl:otherwise>No <code>__Host-</code> or <code>__Secure-</code> prefix</xsl:otherwise>
  </xsl:choose>
</xsl:template>

<xsl:template match="check[@id = 'session-timeout']" mode="bzadmin-security">
  <xsl:value-of select="if (xs:integer(@minutes) le 0) then 'Sessions do not expire' else concat(@minutes, ' minute', if (@minutes = '1') then '' else 's', ' without a request')"/>
</xsl:template>

<xsl:template match="check[@id = 'jsp-servlet']" mode="bzadmin-security">
  <xsl:choose>
    <xsl:when test="@handler = 'engine'">A JSP engine runs the JSP extensions</xsl:when>
    <xsl:when test="@handler = 'default'">The default servlet would serve the source of JSP files</xsl:when>
    <xsl:when test="@handler = 'other'">Another servlet handles the JSP extensions</xsl:when>
    <xsl:when test="@handler = 'no-jsp'">No JSP engine: the JSP extensions answer 500. To answer 404, use Berlioz Kickstart 0.14.8, which maps them to <code>NotFoundServlet</code></xsl:when>
    <xsl:when test="@handler = 'not-found'">The JSP extensions answer 404 (<code>NotFoundServlet</code>)</xsl:when>
    <xsl:otherwise>No servlet handles the JSP extensions: they answer 404</xsl:otherwise>
  </xsl:choose>
  <xsl:if test="@servlet = 'active' and @mapped = 'true' and @handler != 'engine'">; a JSP engine is mapped to other URL patterns</xsl:if>
</xsl:template>

<xsl:template match="check[@id = 'directory-listing']" mode="bzadmin-security">
  <xsl:choose>
    <xsl:when test="@servlet = 'other'">Unknown: the servlet mapped to <code>/</code> is not Jetty's or Tomcat's</xsl:when>
    <xsl:when test="@servlet = 'none'">No default servlet: folders are not listed</xsl:when>
    <xsl:otherwise><xsl:value-of select="if (@allowed = 'true') then 'On' else 'Off'"/> (<xsl:value-of select="f:container-name(@servlet)"/>)</xsl:otherwise>
  </xsl:choose>
</xsl:template>

<xsl:template match="check[@id = 'default-servlet-writes']" mode="bzadmin-security">
  <xsl:choose>
    <xsl:when test="@servlet = 'other'">Unknown: the servlet mapped to <code>/</code> is not Jetty's or Tomcat's</xsl:when>
    <xsl:when test="@servlet = 'none'">No default servlet</xsl:when>
    <xsl:when test="@writable = 'true'">Accepts <code>PUT</code> and <code>DELETE</code> (<xsl:value-of select="f:container-name(@servlet)"/>)</xsl:when>
    <xsl:otherwise>Read-only (<xsl:value-of select="f:container-name(@servlet)"/>)</xsl:otherwise>
  </xsl:choose>
</xsl:template>

<xsl:template match="check[@id = ('request-log-retention', 'server-header', 'error-pages', 'https-everywhere', 'proxy-restrictions', 'direct-access')]" mode="bzadmin-security">
  <xsl:text>Cannot be seen by the application</xsl:text>
</xsl:template>

<xsl:template match="check[@id = 'request-https']" mode="bzadmin-security">
  <xsl:value-of select="if (@secure = 'true') then 'Reached the container over HTTPS' else 'Reached the container over plain HTTP'"/>
</xsl:template>

<xsl:template match="check[@id = 'client-address']" mode="bzadmin-security">
  <xsl:variable name="header" select="if (@header = 'forwarded') then 'Forwarded' else 'X-Forwarded-For'"/>
  <xsl:choose>
    <xsl:when test="@applied = 'true'">From <code><xsl:value-of select="@address"/></code>: the forwarded address, applied by the container</xsl:when>
    <xsl:when test="@applied = 'false'">From <code><xsl:value-of select="@address"/></code>, which <code><xsl:value-of select="$header"/></code> does not list: the container does not apply it</xsl:when>
    <xsl:when test="@internal = 'true'">From <code><xsl:value-of select="@address"/></code>, an internal address, without forwarded header</xsl:when>
    <xsl:otherwise>From <code><xsl:value-of select="@address"/></code>, without forwarded header</xsl:otherwise>
  </xsl:choose>
</xsl:template>

<!-- The name of a container, from the facts of a check -->
<xsl:function name="f:container-name" as="xs:string">
  <xsl:param name="container" as="xs:string?"/>
  <xsl:sequence select="if ($container = 'jetty') then 'Jetty' else if ($container = 'tomcat') then 'Tomcat' else 'other container'"/>
</xsl:function>

<!--
  What to do: for a check that needs attention, how to fix it; for one to verify, what to check.
  A setting acceptable in development only is marked Verify without an environment hint.
-->

<xsl:template match="check" mode="bzadmin-security-fix"/>

<!-- The start of what to do with a setting acceptable in development only, without a hint -->
<xsl:template name="bzadmin-security-unless-development">
  <xsl:if test="@result = 'verify'">Unless this host is used for development: </xsl:if>
</xsl:template>

<xsl:template match="check[@id = 'environment']" mode="bzadmin-security-fix">
  <p>Set <code>berlioz.admin.environment</code> to <code>production</code> or <code>development</code> in the configuration of this mode.</p>
</xsl:template>

<xsl:template match="check[@id = 'berlioz-mapping']" mode="bzadmin-security-fix">
  <p>In <code>web.xml</code>, map the Berlioz servlets to <code>*.html</code> and <code>*.xml</code>, or to <code>/html/*</code> and <code>/xml/*</code>.
    The console shows the details at startup.</p>
</xsl:template>

<xsl:template match="check[@id = 'admin-filter']" mode="bzadmin-security-fix">
  <p>In <code>web.xml</code>, declare <code>org.pageseeder.bzadmin.access.AdminFilter</code> and map it to the admin services, after the host's authentication.</p>
</xsl:template>

<xsl:template match="check[@id = 'admin-filter-coverage']" mode="bzadmin-security-fix">
  <p>In <code>web.xml</code>, map <code>AdminFilter</code> to <xsl:value-of select="string-join(for $r in tokenize(@uncovered, ' ') return concat($r, '*'), ' and ')"/>, or to the Berlioz servlets by name.</p>
</xsl:template>

<xsl:template match="check[@id = 'admin-filter-order']" mode="bzadmin-security-fix">
  <p>In <code>web.xml</code>, check that the mapping of <code>AdminFilter</code> comes after the host's authentication,
    for <code>REQUEST</code> and the <code>FORWARD</code> and <code>ERROR</code> dispatches the host uses.</p>
</xsl:template>

<xsl:template match="check[@id = 'fallback-login']" mode="bzadmin-security-fix">
  <p>
    <xsl:choose>
      <xsl:when test="@password = 'incomplete'">Set both <code>berlioz.admin.username</code>, without <code>:</code>, and <code>berlioz.admin.password</code>, or remove both.</xsl:when>
      <xsl:when test="@password = 'invalid'">Make a new password hash in the Login view and set it as <code>berlioz.admin.password</code>.</xsl:when>
      <xsl:otherwise><xsl:call-template name="bzadmin-security-unless-development"/>replace the password with a hash, made in the Login view.</xsl:otherwise>
    </xsl:choose>
  </p>
</xsl:template>

<xsl:template match="check[@id = 'local-proxy']" mode="bzadmin-security-fix">
  <p><xsl:call-template name="bzadmin-security-unless-development"/>remove <code>berlioz.admin.local-proxy</code>, and use a password hash over HTTPS.</p>
</xsl:template>

<xsl:template match="check[@id = 'configuration-load']" mode="bzadmin-security-fix">
  <p>Fix the cause shown on the Config page, then reload the configuration.</p>
</xsl:template>

<xsl:template match="check[@id = 'control-network']" mode="bzadmin-security-fix">
  <p><xsl:call-template name="bzadmin-security-unless-development"/>set <code>berlioz.control.network</code> to <code>off</code>, the default,
    and reload with a control key or from the admin pages.</p>
</xsl:template>

<xsl:template match="check[@id = 'error-detail']" mode="bzadmin-security-fix">
  <p><xsl:call-template name="bzadmin-security-unless-development"/>set <code>berlioz.errors.detail</code> to <code>minimal</code>, the default, or <code>standard</code>.</p>
</xsl:template>

<xsl:template match="check[@id = 'profiling']" mode="bzadmin-security-fix">
  <p><xsl:call-template name="bzadmin-security-unless-development"/>remove <code>berlioz.profile</code>, or set it to <code>false</code>.</p>
</xsl:template>

<xsl:template match="check[@id = 'log-retention']" mode="bzadmin-security-fix">
  <xsl:choose>
    <xsl:when test="@never-rolled != '0' or @never-deleted != '0'">
      <p><xsl:call-template name="bzadmin-security-unless-development"/>roll the files and limit their age and total size, unless another tool, such as <code>logrotate</code>, does so. For example:</p>
      <pre><code>&lt;rollingPolicy class="ch.qos.logback.core.rolling.SizeAndTimeBasedRollingPolicy"&gt;
  &lt;fileNamePattern&gt;/var/log/app/app.%d{yyyy-MM-dd}.%i.log.gz&lt;/fileNamePattern&gt;
  &lt;maxFileSize&gt;50MB&lt;/maxFileSize&gt;
  &lt;maxHistory&gt;30&lt;/maxHistory&gt;
  &lt;totalSizeCap&gt;1GB&lt;/totalSizeCap&gt;
&lt;/rollingPolicy&gt;</code></pre>
    </xsl:when>
    <xsl:when test="@time-limited != '0'">
      <p>Check that the rolling policies have a <code>totalSizeCap</code>: <code>maxHistory</code> does not limit the size of the files, and logback does not let the application read the cap.</p>
    </xsl:when>
  </xsl:choose>
  <xsl:if test="@unknown != '0'">
    <p>Check what limits the files of the appenders whose limits are unknown, such as a custom rolling policy or a <code>SiftingAppender</code>.</p>
  </xsl:if>
</xsl:template>

<xsl:template match="check[@id = 'log-location']" mode="bzadmin-security-fix">
  <xsl:choose>
    <xsl:when test="@exposed != '0'"><p>Write the log files and their archives outside the web application, or in <code>WEB-INF</code>, then delete the files left there.</p></xsl:when>
    <xsl:otherwise><p>Check that no appender writes in the web application outside <code>WEB-INF</code>.</p></xsl:otherwise>
  </xsl:choose>
</xsl:template>

<xsl:template match="check[@id = 'audit-log']" mode="bzadmin-security-fix">
  <p>Set the level of <code>org.pageseeder.bzadmin.audit</code> to <code>INFO</code><xsl:if test="@output = 'false'">, and attach an appender that writes to it or to the root logger</xsl:if>:</p>
  <pre><code>&lt;logger name="org.pageseeder.bzadmin.audit" level="INFO"&gt;
  &lt;appender-ref ref="FILE"/&gt;
&lt;/logger&gt;</code></pre>
  <p>Leave out the <code>appender-ref</code> if the root logger already has that appender.</p>
</xsl:template>

<xsl:template match="check[@id = 'log-level']" mode="bzadmin-security-fix">
  <p><xsl:call-template name="bzadmin-security-unless-development"/>set the level of the root logger to <code>INFO</code> or <code>WARN</code>,
    and a finer level only on the loggers that need it, while they need it.</p>
</xsl:template>

<xsl:template match="check[@id = 'request-log-retention']" mode="bzadmin-security-fix">
  <p>If the container writes a request log, check that old files are deleted, and that none is in the web application outside <code>WEB-INF</code>.
    <xsl:choose>
      <xsl:when test="@container = 'jetty'">In Jetty, <code>retainDays</code> of the <code>RequestLogWriter</code> is 31 days by default; 0 keeps the files for ever
        (with Jetty's distribution, <code>jetty.requestlog.retainDays</code> in <code>start.d/requestlog.ini</code>).</xsl:when>
      <xsl:when test="@container = 'tomcat'">Tomcat's <code>AccessLogValve</code> keeps the files for ever by default: set <code>maxDays</code>.</xsl:when>
      <xsl:otherwise>See the container's own configuration.</xsl:otherwise>
    </xsl:choose>
  </p>
</xsl:template>

<xsl:template match="check[@id = 'session-tracking']" mode="bzadmin-security-fix">
  <p>Limit tracking to cookies in <code>web.xml</code>:</p>
  <pre><code>&lt;session-config&gt;
  &lt;tracking-mode&gt;COOKIE&lt;/tracking-mode&gt;
&lt;/session-config&gt;</code></pre>
</xsl:template>

<xsl:template match="check[@id = ('session-cookie-secure', 'session-cookie-http-only')]" mode="bzadmin-security-fix">
  <xsl:variable name="attribute" select="if (@id = 'session-cookie-secure') then 'Secure' else 'HttpOnly'"/>
  <xsl:variable name="element" select="if (@id = 'session-cookie-secure') then 'secure' else 'http-only'"/>
  <p>The container can set <code><xsl:value-of select="$attribute"/></code> itself: check the <code>Set-Cookie</code> header of the session cookie that browsers receive over HTTPS.
    To set it in the application, in <code>web.xml</code>:</p>
  <pre><code>&lt;session-config&gt;
  &lt;cookie-config&gt;
    &lt;<xsl:value-of select="$element"/>&gt;true&lt;/<xsl:value-of select="$element"/>&gt;
  &lt;/cookie-config&gt;
&lt;/session-config&gt;</code></pre>
</xsl:template>

<xsl:template match="check[@id = 'jsp-servlet']" mode="bzadmin-security-fix">
  <xsl:choose>
    <xsl:when test="@handler = ('default', 'other')">
      <p>
        <xsl:choose>
          <xsl:when test="@handler = 'default'">Check that the web application has no JSP files outside <code>WEB-INF</code>.</xsl:when>
          <xsl:otherwise>Check what the servlet mapped to the JSP extensions answers.</xsl:otherwise>
        </xsl:choose>
        Unless the application uses JSP, map the JSP extensions to a servlet that answers 404: Berlioz Kickstart 0.14.8 maps them to <code>NotFoundServlet</code>, or in <code>web.xml</code>:</p>
      <pre><code>&lt;servlet&gt;
  &lt;servlet-name&gt;NotFound&lt;/servlet-name&gt;
  &lt;servlet-class&gt;org.pageseeder.berlioz.servlet.NotFoundServlet&lt;/servlet-class&gt;
&lt;/servlet&gt;
&lt;servlet-mapping&gt;
  &lt;servlet-name&gt;NotFound&lt;/servlet-name&gt;
  &lt;url-pattern&gt;*.jsp&lt;/url-pattern&gt;
  &lt;url-pattern&gt;*.jspf&lt;/url-pattern&gt;
  &lt;url-pattern&gt;*.jspx&lt;/url-pattern&gt;
  &lt;url-pattern&gt;*.xsp&lt;/url-pattern&gt;
  &lt;url-pattern&gt;*.JSP&lt;/url-pattern&gt;
  &lt;url-pattern&gt;*.JSPF&lt;/url-pattern&gt;
  &lt;url-pattern&gt;*.JSPX&lt;/url-pattern&gt;
  &lt;url-pattern&gt;*.XSP&lt;/url-pattern&gt;
&lt;/servlet-mapping&gt;</code></pre>
      <p>With Berlioz 0.14.7 or earlier, any servlet that answers 404 does the same.</p>
    </xsl:when>
    <xsl:otherwise>
      <p>Check whether the application uses JSP. If it does not, use Berlioz Kickstart 0.14.8, which maps the JSP extensions to <code>NotFoundServlet</code> (404), or remove the JSP engine from the container (on Tomcat, Jasper).</p>
    </xsl:otherwise>
  </xsl:choose>
</xsl:template>

<xsl:template match="check[@id = 'directory-listing']" mode="bzadmin-security-fix">
  <xsl:choose>
    <xsl:when test="@servlet = 'jetty'">
      <p>Use Berlioz Kickstart, whose web fragment turns listings off, or set the context parameter in <code>web.xml</code>:</p>
      <pre><code>&lt;context-param&gt;
  &lt;param-name&gt;org.eclipse.jetty.servlet.Default.dirAllowed&lt;/param-name&gt;
  &lt;param-value&gt;false&lt;/param-value&gt;
&lt;/context-param&gt;</code></pre>
    </xsl:when>
    <xsl:when test="@servlet = 'tomcat'"><p>Remove the <code>listings</code> parameter of the default servlet, or set it to <code>false</code>.</p></xsl:when>
    <xsl:otherwise><p>Check that the servlet mapped to <code>/</code> does not list the files of a folder.</p></xsl:otherwise>
  </xsl:choose>
</xsl:template>

<xsl:template match="check[@id = 'default-servlet-writes']" mode="bzadmin-security-fix">
  <p>
    <xsl:choose>
      <xsl:when test="@servlet = 'tomcat'">Remove the <code>readonly</code> parameter of the default servlet, or set it to <code>true</code>.</xsl:when>
      <xsl:otherwise>Check that the servlet mapped to <code>/</code> does not accept <code>PUT</code> or <code>DELETE</code>.</xsl:otherwise>
    </xsl:choose>
  </p>
</xsl:template>

<xsl:template match="check[@id = 'server-header']" mode="bzadmin-security-fix">
  <p>Check that responses have no <code>Server</code> header with the server's version.
    <xsl:choose>
      <xsl:when test="@container = 'jetty'">Jetty sends its version by default: set <code>sendServerVersion</code> of the HTTP configuration to <code>false</code>
        (with Jetty's distribution, <code>jetty.httpConfig.sendServerVersion=false</code> in <code>start.d/server.ini</code>).</xsl:when>
      <xsl:when test="@container = 'tomcat'">Tomcat 8.5 and later send none unless a connector's <code>server</code> attribute is set: remove it, or set it to a value without a version.
        The application itself can still set the header.</xsl:when>
      <xsl:otherwise>See the container's own configuration.</xsl:otherwise>
    </xsl:choose>
  </p>
  <xsl:call-template name="bzadmin-security-outside-link"/>
</xsl:template>

<xsl:template match="check[@id = 'error-pages']" mode="bzadmin-security-fix">
  <p>Check that the container's error pages do not show its version, server information or stack traces:
    <xsl:choose>
      <xsl:when test="@container = 'jetty'">in Jetty, the error handler.</xsl:when>
      <xsl:when test="@container = 'tomcat'">in Tomcat, set <code>showReport</code> and <code>showServerInfo</code> of the <code>ErrorReportValve</code> to <code>false</code>.</xsl:when>
      <xsl:otherwise>see the container's own configuration.</xsl:otherwise>
    </xsl:choose>
  </p>
  <xsl:call-template name="bzadmin-security-outside-link"/>
</xsl:template>

<xsl:template match="check[@id = 'request-https']" mode="bzadmin-security-fix">
  <p>If a proxy terminates HTTPS, check that it forwards the scheme (<code>X-Forwarded-Proto</code> or <code>Forwarded</code>) and that the container applies it.
    Otherwise, serve the application over HTTPS.</p>
</xsl:template>

<xsl:template match="check[@id = 'client-address']" mode="bzadmin-security-fix">
  <xsl:choose>
    <xsl:when test="@result = 'attention'">
      <p>Have the container apply the forwarded headers from the proxy: on Jetty, a <code>ForwardedRequestCustomizer</code> (the <code>http-forwarded</code> module);
        on Tomcat, a <code>RemoteIpValve</code> whose <code>internalProxies</code> or <code>trustedProxies</code> include the proxy (it reads <code>X-Forwarded-For</code>, not <code>Forwarded</code>).
        If no proxy is in front, a client sent the header itself: nothing to change.</p>
    </xsl:when>
    <xsl:otherwise>
      <p><xsl:call-template name="bzadmin-security-unless-development"/>if a proxy is in front, check that it sends <code>X-Forwarded-For</code> and that the container applies it.
        Otherwise, this is a client on the same machine or network.</p>
    </xsl:otherwise>
  </xsl:choose>
  <p>For the request log, Tomcat's <code>AccessLogValve</code> also needs <code>requestAttributesEnabled="true"</code>, which the application cannot see.</p>
</xsl:template>

<xsl:template match="check[@id = 'https-everywhere']" mode="bzadmin-security-fix">
  <p>Check that every user reaches the application over HTTPS, that plain HTTP redirects to it, and that responses have a <code>Strict-Transport-Security</code> header.</p>
  <xsl:call-template name="bzadmin-security-outside-link"/>
</xsl:template>

<xsl:template match="check[@id = 'proxy-restrictions']" mode="bzadmin-security-fix">
  <p>Check that the proxy restricts <code>/bzadmin</code> to the administrators' networks or users, and blocks the Berlioz control parameters
    (<code>berlioz-reload</code>, <code>berlioz-profile</code>) unless they are needed from outside.</p>
  <xsl:call-template name="bzadmin-security-outside-link"/>
</xsl:template>

<xsl:template match="check[@id = 'direct-access']" mode="bzadmin-security-fix">
  <p>Check that the container's port cannot be reached without the proxy: bind it to the loopback or a private interface, or block it with a firewall.</p>
  <xsl:call-template name="bzadmin-security-outside-link"/>
</xsl:template>

<!-- From a check to verify that tools can test from outside, to the section that lists them -->
<xsl:template name="bzadmin-security-outside-link">
  <p><a href="#security-outside">Test from outside</a> to check what users receive.</p>
</xsl:template>

<!--
  Tools that test the public site from the internet, which the application cannot see: the only
  external links of the view. Plain links: nothing is sent to them unless the admin opens one, and
  never the host name (noreferrer).
-->
<xsl:template name="bzadmin-security-outside">
<section id="security-outside" class="security-outside">
  <h3>Test from outside</h3>
  <div class="panel">
    <p>Most of what is marked Verify is in front of the application: these tools request the public site from the internet and check part of it.
      They cannot reach a site on a private network, and they see only what the site sends to them.</p>
    <ul>
      <li><a href="https://www.ssllabs.com/ssltest/" rel="noreferrer">Qualys SSL Labs</a>: the TLS configuration and certificate of the site, and HSTS.
        Tick "Do not show the results on the boards" to keep the host off its public lists.</li>
      <li><a href="https://developer.mozilla.org/en-US/observatory" rel="noreferrer">Mozilla HTTP Observatory</a>: the security headers of a page,
        including <code>Content-Security-Policy</code> and <code>Strict-Transport-Security</code>, and its cookies.</li>
      <li><a href="https://csp-evaluator.withgoogle.com/" rel="noreferrer">CSP Evaluator</a>: a closer look at a <code>Content-Security-Policy</code>.</li>
      <li><a href="https://internet.nl/" rel="noreferrer">Internet.nl</a>: the domain of the site, such as DNSSEC, CAA and IPv6, as well as HTTPS,
        and in a separate test the email of the domain, such as DMARC.</li>
    </ul>
    <p>Or with <code>curl</code>, from outside the network:</p>
    <xsl:variable name="location" select="/root/header/location"/>
    <!-- An IPv6 address in brackets -->
    <xsl:variable name="host" select="if (contains($location/@host, ':') and not(starts-with($location/@host, '['))) then concat('[', $location/@host, ']') else string($location/@host)"/>
    <xsl:variable name="default-port" select="not(string($location/@port)) or ($location/@scheme = 'http' and $location/@port = '80') or ($location/@scheme = 'https' and $location/@port = '443')"/>
    <xsl:variable name="origin" select="concat($location/@scheme, '://', $host, if ($default-port) then '' else concat(':', $location/@port))"/>
    <xsl:variable name="context" select="string(/root/header/path/@context)"/>
    <xsl:variable name="site" select="concat($origin, $context)"/>
    <ul class="security-commands">
      <li>
        <p>The headers of a page, such as <code>Server</code> and <code>Strict-Transport-Security</code>:</p>
        <xsl:call-template name="bzadmin-security-command">
          <xsl:with-param name="command" select="concat('curl -sI ', f:shell-quote(concat($site, '/')))"/>
        </xsl:call-template>
      </li>
      <li>
        <p>An error page, which should not name the container or its version:</p>
        <xsl:call-template name="bzadmin-security-command">
          <xsl:with-param name="command" select="concat('curl -s ', f:shell-quote(concat($site, '/missing-page')))"/>
        </xsl:call-template>
      </li>
      <li>
        <p>Plain HTTP, which should redirect to HTTPS:</p>
        <xsl:call-template name="bzadmin-security-command">
          <xsl:with-param name="command" select="concat('curl -sI ', f:shell-quote(concat('http://', $host, $context, '/')))"/>
        </xsl:call-template>
      </li>
      <li>
        <p>An admin page, from a network without access to it: the proxy should refuse the request. A login page or a <code>401</code> from the application means that it got through.</p>
        <xsl:call-template name="bzadmin-security-command">
          <xsl:with-param name="command" select="concat('curl -sI ', f:shell-quote(concat($origin, f:to-path('/bzadmin/application'))))"/>
        </xsl:call-template>
      </li>
      <li>
        <p>The container's own port, which should not answer: replace <code>8080</code> with the port of its connector.</p>
        <xsl:call-template name="bzadmin-security-command">
          <xsl:with-param name="command" select="concat('curl -sI ', f:shell-quote(concat('http://', $host, ':8080/')))"/>
        </xsl:call-template>
      </li>
    </ul>
    <p>For a site on a private network, or another port than 443, <a href="https://testssl.sh/" rel="noreferrer">testssl.sh</a> checks the TLS configuration
      and certificate from a terminal that can reach the site, without an online tool:</p>
    <ul class="security-commands">
      <li>
        <xsl:call-template name="bzadmin-security-command">
          <xsl:with-param name="command" select="concat('testssl.sh ', f:shell-quote(if ($location/@scheme = 'https') then $origin else concat('https://', $host)))"/>
        </xsl:call-template>
      </li>
    </ul>
  </div>
</section>
</xsl:template>

<!-- A command to paste in a terminal, with a button that copies it -->
<xsl:template name="bzadmin-security-command">
  <xsl:param name="command" as="xs:string"/>
  <div class="security-command">
    <pre><code><xsl:value-of select="$command"/></code></pre>
    <button type="button" class="button small hollow security-command-copy">Copy<span class="visually-hidden"> the command</span></button>
  </div>
</xsl:template>

<!-- A value in single quotes for a POSIX shell, so that no character of the host name is interpreted -->
<xsl:function name="f:shell-quote" as="xs:string">
  <xsl:param name="value" as="xs:string"/>
  <xsl:sequence select="concat('''', replace($value, '''', '''\\'''''), '''')"/>
</xsl:function>

</xsl:stylesheet>
