<?xml version="1.0"?>
<!--
  A collection of reusable Berlioz Admin functions.

  @author Christophe Lauret
  @version 17 December 2013
-->
<xsl:stylesheet version="2.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                              xmlns:f="http://pageseeder.org/berlioz/xslt/function"
                              xmlns:xs="http://www.w3.org/2001/XMLSchema"
                              exclude-result-prefixes="#all">

<!-- Reference to the Berlioz header -->
<xsl:variable name="bzheader" select="/root/header"/>

<!--
  Constructs the path adding the required context, prefix and extension.

  @param path the path to go to regardless of context or extension.
  @return the reconstructed path
-->
<!--
  The placeholder for a value that is not available: missing, not reported or not loaded yet.
  A value that means nothing or none is a word instead ("No", "None", "No limit"), and zero is 0.
-->
<xsl:function name="f:not-available" as="element(span)">
  <span class="muted" title="Not available"><span role="img" aria-label="Not available">—</span></span>
</xsl:function>

<xsl:function name="f:xml-url" as="xs:string">
  <xsl:param name="path" as="xs:string"/>
  <xsl:sequence select="if ($bzheader/path/@prefix != '')
                        then concat($bzheader/path/@context, '/xml', $path)
                        else concat($bzheader/path/@context, $path, '.xml')"/>
</xsl:function>

<xsl:function name="f:to-path" as="xs:string">
  <xsl:param name="path" as="xs:string"/>
  <xsl:value-of select="concat($bzheader/path/@context, $bzheader/path/@prefix, $path, $bzheader/path/@extension)"/>
</xsl:function>

<!--
  Return the title based on the specified Berlioz service
  @param service the service
  @return the corresponding page title
-->
<xsl:function name="f:to-page-title" as="xs:string">
  <xsl:param name="service" as="xs:string"/>
  <xsl:choose>
    <xsl:when test="starts-with($service, 'bzadmin-config')"  >Config</xsl:when>
    <xsl:when test="starts-with($service, 'bzadmin-services')">Services</xsl:when>
    <xsl:when test="starts-with($service, 'bzadmin-cache')"   >Cache</xsl:when>
    <xsl:when test="starts-with($service, 'bzadmin-files')"   >PSML</xsl:when>
    <xsl:when test="starts-with($service, 'bzadmin-xslt')"    >XSLT</xsl:when>
    <xsl:when test="starts-with($service, 'bzadmin-application')">Application</xsl:when>
    <xsl:when test="starts-with($service, 'bzadmin-logs')"    >Logs</xsl:when>
    <xsl:when test="starts-with($service, 'bzadmin-system')"  >System</xsl:when>
  </xsl:choose>
</xsl:function>

<!--
  The class of the generator producing the content: for the generators of Berlioz
  used through org.pageseeder.bzadmin.guard, the class they delegate to.

  @param class the class of the generator in the services.
-->
<xsl:function name="f:generator-class" as="xs:string">
  <xsl:param name="class" as="xs:string?"/>
  <xsl:sequence select="if (starts-with($class, 'org.pageseeder.bzadmin.guard.'))
                        then concat('org.pageseeder.', substring-after($class, 'org.pageseeder.bzadmin.guard.'))
                        else string($class)"/>
</xsl:function>

<!--
  The host's main package root (berlioz.admin.app-package), labelled [app]: empty when not set or
  invalid, or when the page has no content 'application-package' (GetApplicationPackage)
-->
<xsl:variable name="bzadmin-app-package" as="xs:string"
              select="string((/root/content[@name = 'application-package']/application-package/@root)[1])"/>

<!--
  The known package of a class: the host's package root or a built-in package, the longest that
  contains the class, the host's on a tie. Known packages describe namespaces, not verified JAR
  provenance.

  @param class the fully qualified class name
  @return the package, or an empty string
-->
<xsl:function name="f:known-package" as="xs:string">
  <xsl:param name="class" as="xs:string?"/>
  <xsl:variable name="packages" select="($bzadmin-app-package[. != ''], 'org.pageseeder.berlioz', 'org.pageseeder.bzadmin',
    'org.pageseeder.bzindex', 'org.pageseeder.bastille', 'org.pageseeder.flint', 'org.pageseeder.bridge', 'net.sf.ehcache', 'org.hibernate')"/>
  <xsl:variable name="matches" select="$packages[starts-with($class, concat(., '.'))]"/>
  <xsl:variable name="longest" select="max(for $m in $matches return string-length($m))"/>
  <xsl:sequence select="string($matches[string-length(.) = $longest][1])"/>
</xsl:function>

<!--
  The label of a known package: 'app' for the host's package root, otherwise its last segment

  @param package the known package (see f:known-package)
  @return the label, or an empty string
-->
<xsl:function name="f:package-origin" as="xs:string">
  <xsl:param name="package" as="xs:string"/>
  <xsl:sequence select="if ($package = '') then ''
                        else if ($package = $bzadmin-app-package) then 'app'
                        else string(tokenize($package, '\.')[last()])"/>
</xsl:function>

<xsl:function name="f:generator-origin" as="xs:string">
  <xsl:param name="class" as="xs:string?"/>
  <xsl:sequence select="f:package-origin(f:known-package(f:generator-class($class)))"/>
</xsl:function>

<!--
  The class of the label of a known package: 'generator-origin', plus a modifier for the
  packages shown in their own colour (see f:origin-modifier).

  @param origin the label of the package (see f:package-origin)
-->
<xsl:function name="f:origin-class" as="xs:string">
  <xsl:param name="origin" as="xs:string?"/>
  <xsl:sequence select="string-join(('generator-origin', f:origin-modifier($origin)), ' ')"/>
</xsl:function>

<!--
  The class of the packages shown in their own colour: the host's package root and bzindex.

  @param origin the label of the package (see f:package-origin)
-->
<xsl:function name="f:origin-modifier" as="xs:string?">
  <xsl:param name="origin" as="xs:string?"/>
  <xsl:sequence select="if ($origin = ('app', 'bzindex')) then concat('origin-', $origin) else ()"/>
</xsl:function>

<!--
  The name of a class after its known package root, starting with a dot: the root is replaced by
  its label and the subpackages are kept, as in f:abbr-classname.

  @param class the fully qualified class name
  @return the rest of the name, or an empty string when the class is in no known package
-->
<xsl:function name="f:package-relative-name" as="xs:string">
  <xsl:param name="class" as="xs:string?"/>
  <xsl:variable name="package" select="f:known-package($class)"/>
  <xsl:sequence select="if ($package != '') then substring($class, string-length($package) + 1) else ''"/>
</xsl:function>

<xsl:function name="f:generator-label" as="xs:string">
  <xsl:param name="class" as="xs:string?"/>
  <xsl:variable name="normalized" select="f:generator-class($class)"/>
  <xsl:variable name="origin" select="f:generator-origin($normalized)"/>
  <xsl:sequence select="if ($origin != '') then concat('[', $origin, ']', f:package-relative-name($normalized)) else $normalized"/>
</xsl:function>

<!-- Native popovers expose selectable names without changing table layout. -->
<xsl:function name="f:generator-name" as="element()">
  <xsl:param name="class" as="xs:string?"/>
  <xsl:param name="id" as="xs:string"/>
  <xsl:variable name="normalized" select="f:generator-class($class)"/>
  <xsl:variable name="origin" select="f:generator-origin($normalized)"/>
  <xsl:choose>
    <xsl:when test="$origin != ''">
      <div class="generator-name">
        <button type="button" class="info-button link-button generator-name-button" popovertarget="{$id}" aria-label="{concat(f:generator-label($normalized), ': full class name')}"><span class="{f:origin-class($origin)}">[<xsl:value-of select="$origin"/>]</span><xsl:value-of select="f:package-relative-name($normalized)"/></button>
        <div id="{$id}" class="info-popover generator-name-popover" popover="" role="group" aria-label="Full class name">
          <code class="generator-full-name"><xsl:value-of select="$normalized"/></code>
          <button type="button" class="link-button" popovertarget="{$id}" popovertargetaction="hide">Close</button>
        </div>
      </div>
    </xsl:when>
    <xsl:otherwise><span class="generator-full-name"><xsl:value-of select="$normalized"/></span></xsl:otherwise>
  </xsl:choose>
</xsl:function>

<!--
  Abbreviate the classname
  @param the fullname of the class.
-->
<xsl:function name="f:abbr-classname">
  <xsl:param name="classname"/>
  <xsl:variable name="package" select="f:known-package($classname)"/>
  <xsl:choose>
    <xsl:when test="$package != ''"><xsl:variable name="origin" select="f:package-origin($package)"/><abbr title="{$package}"><xsl:if test="f:origin-modifier($origin)"><xsl:attribute name="class" select="f:origin-modifier($origin)"/></xsl:if>[<xsl:value-of select="$origin"/>]</abbr><xsl:value-of select="substring($classname, string-length($package) + 1)"/></xsl:when>
    <xsl:otherwise><xsl:value-of select="$classname"/></xsl:otherwise>
  </xsl:choose>
</xsl:function>

<!--
  Return a long string representation of a duration
  @param time The time in seconds
-->
<xsl:function name="f:duration-long">
  <xsl:param name="time"/>
  <span title="{$time}s">
  <xsl:choose>
    <xsl:when test="not($time)">—</xsl:when>
    <xsl:when test="$time = 0"><i>eternal</i></xsl:when>
    <xsl:otherwise>
      <xsl:variable name="duration" select="xs:duration(concat('PT', $time, 'S'))"/>
      <xsl:variable name="days"     select="days-from-duration($duration)"/>
      <xsl:variable name="hours"    select="hours-from-duration($duration)"/>
      <xsl:variable name="minutes"  select="minutes-from-duration($duration)"/>
      <xsl:variable name="seconds"  select="seconds-from-duration($duration)"/>
      <xsl:choose>
        <xsl:when test="$days gt 1"><xsl:value-of select="$days"/> days </xsl:when>
        <xsl:when test="$days gt 0"><xsl:value-of select="$days"/> day </xsl:when>
      </xsl:choose>
      <xsl:choose>
        <xsl:when test="$hours gt 1"><xsl:value-of select="$hours"/> hours </xsl:when>
        <xsl:when test="$hours gt 0"><xsl:value-of select="$hours"/> hour </xsl:when>
      </xsl:choose>
      <xsl:choose>
        <xsl:when test="$minutes gt 1"><xsl:value-of select="$minutes"/> mins </xsl:when>
        <xsl:when test="$minutes gt 0"><xsl:value-of select="$minutes"/> min </xsl:when>
      </xsl:choose>
      <xsl:choose>
        <xsl:when test="$seconds gt 1"><xsl:value-of select="$seconds"/> seconds </xsl:when>
        <xsl:when test="$seconds gt 0"><xsl:value-of select="$seconds"/> second </xsl:when>
      </xsl:choose>
    </xsl:otherwise>
  </xsl:choose>
  </span>
</xsl:function>

<!--
  Return a long string representation of a duration
  @param time The time in seconds
-->
<xsl:function name="f:duration-short">
  <xsl:param name="time"/>
  <span title="{$time}s">
  <xsl:choose>
    <xsl:when test="not($time)">—</xsl:when>
    <xsl:when test="$time = 0"><i>eternal</i></xsl:when>
    <xsl:otherwise>
      <!-- Use the largest unit with at least 2 of it, based on the total so that no unit is lost -->
      <xsl:variable name="total" select="xs:integer(round(number($time)))"/>
      <xsl:choose>
        <xsl:when test="$total ge 2*86400"><xsl:value-of select="$total idiv 86400"/>d </xsl:when>
        <xsl:when test="$total ge 2*3600"><xsl:value-of select="$total idiv 3600"/>h </xsl:when>
        <xsl:when test="$total ge 2*60"><xsl:value-of select="$total idiv 60"/>m </xsl:when>
        <xsl:otherwise><xsl:value-of select="$total"/>s </xsl:otherwise>
      </xsl:choose>
    </xsl:otherwise>
  </xsl:choose>
  </span>
</xsl:function>

<!--
  Returns a date and time in full for a tooltip, in the time zone of the server, with its offset from
  UTC: '23 Oct 2026 at 10:02:03 +11:00'. The offset is the current one, also across a change of
  daylight saving time.
  @param datetime The date and time, in any time zone
-->
<xsl:function name="f:datetime-title" as="xs:string">
  <xsl:param name="datetime" as="xs:dateTime"/>
  <xsl:sequence select="format-dateTime(adjust-dateTime-to-timezone($datetime), '[D1] [MNn,*-3] [Y0001] at [H01]:[m01]:[s01] [Z]')"/>
</xsl:function>

<!--
  Return a long string representation of a duration
  @param time The time in seconds
-->
<xsl:function name="f:datetime-diff">
  <xsl:param name="datetime" as="xs:dateTime"/>
  <time title="{f:datetime-title($datetime)}" datetime="{$datetime}">
    <xsl:variable name="now"      select="current-dateTime()"/>
    <xsl:variable name="past"     select="$datetime lt $now"/>
    <xsl:variable name="diff"     select="if ($past) then $now - $datetime else $datetime - $now"/>
    <xsl:variable name="total"    select="xs:integer(round($diff div xs:dayTimeDuration('PT1S')))"/>
    <xsl:if test="not($past)">in </xsl:if>
    <!-- Use the largest unit with at least 2 of it, based on the total so that no unit is lost -->
    <xsl:choose>
      <xsl:when test="$total ge 2*86400"><xsl:value-of select="$total idiv 86400"/> days</xsl:when>
      <xsl:when test="$total ge 2*3600"><xsl:value-of select="$total idiv 3600"/> hrs</xsl:when>
      <xsl:when test="$total ge 2*60"><xsl:value-of select="$total idiv 60"/> mins</xsl:when>
      <xsl:otherwise><xsl:value-of select="$total"/> secs</xsl:otherwise>
    </xsl:choose>
    <xsl:if test="$past"> ago</xsl:if>
  </time>
</xsl:function>

<!--
  Return a long string representation of a duration
  @param time The time in seconds
-->
<xsl:function name="f:last-modified">
  <xsl:param name="datetime" as="xs:dateTime"/>
  <time title="{f:datetime-title($datetime)}" datetime="{$datetime}">
    <xsl:variable name="now"      select="current-dateTime()"/>
    <xsl:variable name="past"     select="$datetime lt $now"/>
    <xsl:variable name="diff"     select="if ($past) then $now - $datetime else $datetime - $now"/>
    <xsl:variable name="total"    select="xs:integer(round($diff div xs:dayTimeDuration('PT1S')))"/>
    <xsl:variable name="days"     select="$total idiv 86400"/>
    <xsl:if test="not($past)">in </xsl:if>
    <!-- Use the largest unit with at least 2 of it, based on the total so that no unit is lost -->
    <xsl:choose>
      <xsl:when test="$days gt 730"><xsl:value-of select="$days idiv 365"/> years</xsl:when>
      <xsl:when test="$days gt 60"><xsl:value-of select="$days idiv 30"/> months</xsl:when>
      <xsl:when test="$days gt 14"><xsl:value-of select="$days idiv 7"/> weeks</xsl:when>
      <xsl:when test="$total ge 2*86400"><xsl:value-of select="$days"/> days</xsl:when>
      <xsl:when test="$total ge 2*3600"><xsl:value-of select="$total idiv 3600"/> hrs</xsl:when>
      <xsl:when test="$total ge 2*60"><xsl:value-of select="$total idiv 60"/> mins</xsl:when>
      <xsl:otherwise><xsl:value-of select="$total"/> secs</xsl:otherwise>
    </xsl:choose>
    <xsl:if test="$past"> ago</xsl:if>
  </time>
</xsl:function>

<!--
  Returns the size of the file based on the length in bytes

  Examples:
   - 546     -> '546 bytes'
   - 92274   -> '90.1 KB'
   - 1150016 -> '1.1 MB'

  @param the length to
-->
<xsl:function name="f:to-size">
  <xsl:param name="length" as="xs:integer"/>
  <xsl:choose>
    <xsl:when test="$length lt 1000"><xsl:value-of select="$length"/> bytes</xsl:when>
    <xsl:when test="$length lt (1000*1000)"><xsl:value-of select="round-half-to-even($length div 1000,1)"/> KB</xsl:when>
    <xsl:when test="$length lt (1000*1000*1000)"><xsl:value-of select="round-half-to-even($length div (1000*1000),1)"/> MB</xsl:when>
    <xsl:when test="$length lt (1000*1000*1000*1000)"><xsl:value-of select="round-half-to-even($length div (1000*1000*1000),1)"/> GB</xsl:when>
    <xsl:when test="$length lt (1000*1000*1000*1000*1000)"><xsl:value-of select="round-half-to-even($length div (1000*1000*1000*1000),1)"/> TB</xsl:when>
    <xsl:otherwise><xsl:value-of select="round-half-to-even($length div (1000*1000*1000*1000*1000),1)"/> PB</xsl:otherwise>
  </xsl:choose>
</xsl:function>

<!-- A size in bytes, as a string (see f:to-size) -->
<xsl:function name="f:size" as="xs:string">
  <xsl:param name="bytes"/>
  <xsl:sequence select="string-join(f:to-size(xs:integer($bytes)), '')"/>
</xsl:function>

<!-- A count with thousands separators (`1,234`); not for line or column numbers, which are references -->
<xsl:function name="f:count" as="xs:string">
  <xsl:param name="count"/>
  <xsl:sequence select="format-number(number($count), '#,##0')"/>
</xsl:function>

<!-- A fraction from 0 to 1 as a percentage -->
<xsl:function name="f:to-percent" as="xs:string">
  <xsl:param name="fraction"/>
  <xsl:sequence select="concat(format-number(number($fraction) * 100, '0.0'), '%')"/>
</xsl:function>

<!--
  Returns a pretty version of the URI pattern with variables identified and wrapped in a <var>

  Example: /search/{category}/{term} -> /search/<var>{category}</var>/<var>{term}</var>

  @param pattern The URI pattern
-->
<xsl:function name="f:pretty-pattern">
  <xsl:param name="pattern"/>
  <xsl:analyze-string select="$pattern" regex="\{{[^}}]+\}}">
    <xsl:matching-substring><var><xsl:value-of select="."/></var></xsl:matching-substring>
    <xsl:non-matching-substring><xsl:value-of select="."/></xsl:non-matching-substring>
  </xsl:analyze-string>
</xsl:function>

<!--
  A value with the parts redacted by a generator ([REDACTED], Redaction.REDACTED) highlighted.

  @param value the value, as the generator reported it
  @return its text, each redacted part in a span of class "redacted"
-->
<xsl:function name="f:redacted" as="node()*">
  <xsl:param name="value" as="xs:string?"/>
  <xsl:analyze-string select="string($value)" regex="\[REDACTED\]">
    <xsl:matching-substring><span class="redacted"><xsl:value-of select="."/></span></xsl:matching-substring>
    <xsl:non-matching-substring><xsl:value-of select="."/></xsl:non-matching-substring>
  </xsl:analyze-string>
</xsl:function>

</xsl:stylesheet>