import java.time.Duration
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.Random
import java.util.zip.GZIPOutputStream

/*
 * Wrapper Berlioz application used to run the overlay locally.
 *
 *   appRun       overlay from the `overlay` build folders, for development (appRunDebug with a debugger)
 *   appRunWar    packaged WAR, with the JAR overlay in WEB-INF/lib
 */
plugins {
  war
  alias(libs.plugins.berlioz.dev)
}

description = "Berlioz Admin UI (development application)"

evaluationDependsOn(":overlay")
val overlayProject = project(":overlay")
val frontendVersion: String by extra

// The static files of the overlay, which Jetty only serves from JARs (see overlayStaticJar)
val overlayStaticDir = overlayProject.layout.projectDirectory.dir("src/main/resources/META-INF/resources")

// The Berlioz of the host (`-PtestBerlioz=minimum`): the latest by default, for the dev server and the packaged-host
// tests; the minimum of the overlay to qualify it. The host's version wins over the overlay's, as in any host
val testBerlioz = providers.gradleProperty("testBerlioz").getOrElse("latest")
require(testBerlioz in listOf("latest", "minimum")) { "testBerlioz must be latest or minimum: $testBerlioz" }
val berlioz = if (testBerlioz == "latest") libs.latest.berlioz.asProvider() else libs.berlioz.asProvider()
val berliozKickstart = if (testBerlioz == "latest") libs.latest.berlioz.kickstart else libs.berlioz.kickstart

dependencies {
  implementation(overlayProject)

  // Used by SecurityHeadersFilter
  implementation(berlioz)

  // Required for Web App
  providedCompile(libs.servlet.api)

  // Deployed on Berlioz
  runtimeOnly(libs.slf4j.api)
  runtimeOnly(libs.xmlwriter)
  runtimeOnly(libs.glassfish.json)
  runtimeOnly(libs.saxon.he)
  runtimeOnly(libs.logback.core)
  runtimeOnly(libs.logback.classic)
  runtimeOnly(berliozKickstart)

  // The cache managers of DevCacheManagers: EHCache 2, and JCache with EHCache 3 and Caffeine
  implementation(libs.ehcache)
  implementation(libs.jcache.api)
  implementation(libs.ehcache3.asProvider())
  implementation(libs.caffeine.jcache)
}

// Java 11 bytecode whatever the JDK running Gradle (and the dev server)
tasks.withType<JavaCompile>().configureEach {
  options.release.set(11)
}

// The log files of the dev server (WEB-INF/config/logback-local.xml), for the Logs page
val devLogsDir = layout.buildDirectory.dir("dev-logs").get().asFile

// Local dev server (Jetty 12 EE8)
berliozDev {
  mode = "local"
  httpPort = 8999
  httpsPort = 8444
  jvmArgs.add("-Dbzadmin.dev.logs=${devLogsDir.path}")
}

// berlioz-dev runs the overlay as a JAR, like any dependency: a change to its XSLT or services would need
// a restart, and rebuilding the JAR would break the running server. So appRun uses the build folders of the
// overlay instead, with its static files in a JAR of their own (a restart applies a change to those)
val overlayStaticJar = tasks.register<Jar>("overlayStaticJar") {
  description = "Assembles the static files of the overlay for the dev server"
  archiveBaseName.set("bzadmin-static")
  destinationDirectory.set(layout.buildDirectory.dir("dev-static"))
  from(overlayStaticDir) { into("META-INF/resources") }
}

// As in the WAR, without what the container provides (the servlet API)
val devClasspath = files(
    sourceSets.main.map { it.output },
    overlayProject.the<SourceSetContainer>().named("main").map { it.output },
    overlayStaticJar,
    configurations.runtimeClasspath.map { runtime ->
      runtime.incoming.artifactView { componentFilter { it !is ProjectComponentIdentifier } }.files
    }) - configurations.providedRuntime.get()

listOf("appRun", "appRunDebug").forEach { name ->
  tasks.named<JavaExec>(name) {
    inputs.files(devClasspath)
    // The launcher uses the last classpath given: this one replaces the plugin's
    argumentProviders.add(CommandLineArgumentProvider { listOf("--classpath=${devClasspath.asPath}") })
  }
}

// The web application (`war`) has the overlay JAR in WEB-INF/lib, and no copy of its static files

// Older dated log files next to those of the dev server, as logback would have rolled them over,
// so that the Files view of the Logs page has files of several sizes and levels to show: one has a
// stack trace per error, the oldest has more lines than a page shows, and lines longer than shown;
// two are gzip archives, as logback compresses them, one cut short as if still being compressed
val devLogSamples = tasks.register("devLogSamples") {
  description = "Adds dated log files to the log directory of the dev server"
  val dir = devLogsDir
  doLast {
    val today = LocalDate.now()
    val format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
    val messages = mapOf(
      "INFO"  to listOf("Service bzadmin-logs matched GET /bzadmin/logs", "Loaded 42 services", "Cache PSML: 12 entries", "Transformed home.psml in 18 ms"),
      "DEBUG" to listOf("Resolved stylesheet html/default.xsl", "Static file /style/home.css served from the cache", "Parameters: view=files"),
      "WARN"  to listOf("Slow generator GetPsmlContent: 1250 ms", "No PSML file for /content/missing.psml", "Request without nonce"),
      "ERROR" to listOf("Unable to transform /content/home.psml", "Generator failed: GetPsmlContent"))
    val loggers = listOf("o.p.berlioz.servlet.BerliozServlet", "o.p.bzadmin.GetPsmlContent", "o.p.bzadmin.DevStaticCacheFilter", "o.p.berlioz.xslt.XSLTransformer")
    // Days ago, number of lines, and how the file is stored: "log", "gz", or "cut" (gzip cut short)
    for ((days, lines, kind) in listOf(Triple(1, 150, "log"), Triple(2, 600, "log"), Triple(5, 3000, "log"),
        Triple(8, 4000, "gz"), Triple(9, 4000, "cut"))) {
      val date = today.minusDays(days.toLong())
      val file = dir.resolve(if (kind == "log") "app.$date.log" else "app.$date.0.log.gz")
      if (file.exists()) continue
      dir.mkdirs()
      val random = Random(days.toLong())
      var time = date.atTime(7, 0)
      val stream = if (kind == "log") file.outputStream() else GZIPOutputStream(file.outputStream())
      stream.bufferedWriter().use { out ->
        repeat(lines) { i ->
          time = time.plusNanos((2_000L + random.nextInt(30_000)) * 1_000_000)
          val level = when (random.nextInt(20)) { 0 -> "ERROR"; 1, 2 -> "WARN"; 3, 4, 5 -> "DEBUG"; else -> "INFO" }
          val texts = messages.getValue(level)
          val message = if (i == lines / 2) "Request headers: " + "x".repeat(10_000) else texts[random.nextInt(texts.size)]
          out.write("${time.format(format)} [qtp-${random.nextInt(8)}] ${level.padEnd(5)} ${loggers[random.nextInt(loggers.size)]} - $message\n")
          if (level == "ERROR") {
            out.write("javax.xml.transform.TransformerException: Unexpected end of document\n")
            out.write("\tat org.pageseeder.berlioz.xslt.XSLTransformer.transform(XSLTransformer.java:212)\n")
            out.write("\tat org.pageseeder.berlioz.servlet.BerliozServlet.doGet(BerliozServlet.java:148)\n")
            out.write("Caused by: org.xml.sax.SAXParseException: Premature end of file.\n")
            out.write("\t... 24 common frames omitted\n")
          }
        }
      }
      if (kind == "cut") file.writeBytes(file.readBytes().let { it.copyOf(it.size / 2) })
      file.setLastModified(time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
    }
  }
}

// Dated request logs of the last 14 days, so that the Requests view of the Logs page has requests to count
// and the Trends view days to compare: extended NCSA (Jetty's default) with a few NCSA lines, IPv4 and IPv6
// clients, a few lines that are not requests, and one day as a gzip archive. Each file is a whole day of
// the server's time zone, from midnight to midnight, its times in that zone, as Jetty writes them when its
// request log has the server's zone: so every day has its 24 hours (23 or 25 when clocks change), and on
// a server in UTC the files are those of GMT days. The traffic follows the shape of a real application whose
// users are in Sydney, by hour in UTC: busiest in their office hours, a floor of robots at night, weekends
// a little quieter. Some days have an event: a short outage, a surge of crawlers, a burst of 503. Each day
// is made from its date, so it stays the same from one run to the next, and an existing file is kept.
val devRequestLogSamples = tasks.register("devRequestLogSamples") {
  description = "Adds dated request logs to the log directory of the dev server"
  val dir = devLogsDir
  doLast {
    val zone = ZoneId.systemDefault()
    val utc = ZoneId.of("UTC")
    val today = LocalDate.now(zone)
    val time = DateTimeFormatter.ofPattern("dd/MMM/yyyy:HH:mm:ss Z", Locale.ENGLISH)
    val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.ENGLISH)
    // The share of the requests of a day in each hour, from 00:00 UTC, as relative weights
    val weekdayHours = intArrayOf(212, 264, 230, 247, 246, 276, 244, 203, 200, 257, 182, 129, 144, 111, 109, 120, 135, 97, 113, 136, 178, 180, 247, 326)
    val weekendHours = intArrayOf(174, 131, 186, 180, 182, 208, 204, 166, 204, 124, 123, 144, 185, 138, 132, 91, 87, 112, 135, 215, 173, 133, 210, 286)
    // The percentage of requests from robots and tools in each hour, from 00:00 UTC: most of them at night in Sydney
    val robotShare = intArrayOf(28, 24, 26, 28, 25, 24, 25, 30, 32, 28, 38, 45, 39, 51, 56, 55, 51, 61, 53, 40, 34, 33, 25, 22)
    // About a fifth of requests are 404, an eighth redirects or not modified
    val paths = listOf("/", "/", "/home.html", "/home.html", "/home.html", "/style/home.css", "/style/home.css", "/bzadmin/logs.html",
      "/bzadmin/logs/requests.html?id=1", "/api/search?q=jetty", "/api/search?q=berlioz", "/favicon.ico", "/missing.html", "/wp-login.php", "/.env")
    val browsers = listOf("Mozilla/5.0 (Macintosh; Intel Mac OS X 15_2) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.2 Safari/605.1.15",
      "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36",
      "Mozilla/5.0 (iPhone; CPU iPhone OS 18_2 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.2 Mobile/15E148 Safari/604.1",
      "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:133.0) Gecko/20100101 Firefox/133.0")
    val robots = listOf("Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)",
      "Mozilla/5.0 (compatible; bingbot/2.0; +http://www.bing.com/bingbot.htm)", "curl/8.7.1", "python-requests/2.32.3", "Wget/1.24.5")
    // Clients in the documentation ranges: many people from a few hundred addresses, robots from a few
    val people = List(240) { i -> when (i % 4) { 0 -> "2001:db8:${i / 4}::${i % 7 + 1}"; 1 -> "198.51.100.${i / 4 + 1}"; else -> "203.0.113.${i / 2 % 250 + 1}" } }
    val crawlers = listOf("192.0.2.10", "192.0.2.11", "192.0.2.12", "2001:db8:ffff::10")
    for (days in 1..14) {
      val date = today.minusDays(days.toLong())
      val gz = days == 3
      val name = date.format(DateTimeFormatter.ofPattern("yyyy_MM_dd")) + ".request.log"
      val file = dir.resolve(if (gz) "$name.gz" else name)
      if (file.exists() || (!gz && dir.resolve("$name.gz").exists())) continue
      dir.mkdirs()
      val random = Random(date.toEpochDay())
      val weekend = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
      val shape = if (weekend) weekendHours else weekdayHours
      // About 4,600 requests on a weekday and 3,900 at weekends, give or take 15%; almost twice as many on the day of the surge
      val surge = days == 8
      val total = (if (weekend) 3900 else 4600) * (85 + random.nextInt(31)) / 100 * (if (surge) 19 else 10) / 10
      // The server is down for 40 minutes from 14:10 on the day of the outage; 503 for 20 minutes from 12:00 on the day of the burst
      val start = date.atStartOfDay(zone)
      val hours = Duration.between(start, date.plusDays(1).atStartOfDay(zone)).toHours().toInt()
      val stream = if (gz) GZIPOutputStream(file.outputStream()) else file.outputStream()
      var last = start
      var line = 0
      stream.bufferedWriter().use { out ->
        out.write("${start.plusNanos(1_000_000).format(stamp)}:INFO:oejs.Server:main: Started Server@1f2a3b4c{STARTING}\n")
        for (h in 0 until hours) {
          val from = start.plusHours(h.toLong())
          val local = from.hour
          val hour = from.withZoneSameInstant(utc).hour
          val outage = if (days == 5 && local == 14) 600 until 3000 else IntRange.EMPTY
          if (!outage.isEmpty()) out.write("${from.plusSeconds(600).format(stamp)}:INFO:oejs.Server:main: Stopped Server@1f2a3b4c{STOPPING}\n")
          // The requests of the hour, with some noise, at random seconds in order: one in the first and last minutes of the day
          val count = (total.toLong() * shape[hour] / shape.sum() * (80 + random.nextInt(41)) / 100).toInt()
          val seconds = (IntArray(count) { random.nextInt(3600) }.filter { it !in outage }
              + listOfNotNull(if (h == 0) random.nextInt(60) else null, if (h == hours - 1) 3540 + random.nextInt(60) else null)).sorted()
          var restarted = outage.isEmpty()
          for (second in seconds) {
            if (!restarted && second >= outage.last) {
              out.write("${from.plusSeconds(outage.last.toLong()).format(stamp)}:INFO:oejs.Server:main: Started Server@1f2a3b4c{STARTING}\n")
              restarted = true
            }
            val at = from.plusSeconds(second.toLong())
            val robot = random.nextInt(100) < (if (surge && hour in 10..20) 75 else robotShare[hour])
            val path = paths[random.nextInt(paths.size)]
            val status = when {
              days == 11 && local == 12 && second < 1200 && random.nextInt(10) < 3 -> 503
              path == "/missing.html" || path == "/wp-login.php" || path == "/.env" -> 404
              random.nextInt(10_000) == 0 -> 503
              path.endsWith(".css") && random.nextBoolean() -> 304
              path == "/" -> 302
              else -> 200
            }
            val client = if (robot) crawlers[random.nextInt(crawlers.size)] else people[(random.nextDouble() * random.nextDouble() * people.size).toInt()]
            val agent = if (robot) robots[random.nextInt(robots.size)] else browsers[client.hashCode().mod(browsers.size)]
            val request = "\"${if (path.startsWith("/api") && random.nextBoolean()) "POST" else "GET"} $path HTTP/1.1\" $status ${if (status == 304) "-" else (200 + random.nextInt(20_000)).toString()}"
            // A few lines in the NCSA format, without referrer and User Agent
            if (line++ % 50 == 0) out.write("$client - - [${at.format(time)}] $request\n")
            else out.write("$client - - [${at.format(time)}] $request \"-\" \"$agent\"\n")
            last = at
          }
        }
        out.write("${date.plusDays(1).atStartOfDay(zone).minusNanos(1_000_000).format(stamp)}:INFO:oejs.Server:main: Stopped Server@1f2a3b4c{STOPPING}\n")
      }
      file.setLastModified(last.toInstant().toEpochMilli())
    }
  }
}

// Log files that capture the standard output, as a container's do, so that the Files view of the Logs page has
// the messages of Berlioz as it starts and stops to mark: one file in its current format, one in the legacy
// format (berlioz.console=legacy). In each, Berlioz stops after an error, starts with problems, then without
val devConsoleLogSamples = tasks.register("devConsoleLogSamples") {
  description = "Adds captures of the console of Berlioz to the log directory of the dev server"
  val dir = devLogsDir
  doLast {
    val rule = "=".repeat(63)
    fun end(text: String) = text.padEnd(63, '-')
    // The lines of Berlioz: the application stops, starts with problems, and starts without
    val current = listOf(
      """
      Stopping Berlioz 0.14.8, Java 17
            Root        /srv/example/webapp
       FAIL Lifecycle   IndexListener failed to stop: java.lang.IllegalStateException: index is locked
       Stopped in 35 ms with 1 error
      """,
      """
      Starting Berlioz 0.14.8, Java 17
            Root        /srv/example/webapp
       OK   Config      [webinf]/config
       OK   AppData     /srv/example/appdata
       OK   Mode        dev (berlioz.mode)
       OK   Logging     [webinf]/config/logback-dev.xml
       INFO Config      berlioz.control.network = loopback: control parameters are authorized by client address
       OK   Config      [webinf]/config/config-dev.xml (14 properties)
                        berlioz.xslt.cache = auto
       WARN Config      berlioz.errors.detail = full: error responses include exception details
       FAIL Services    no service configuration
                        looked for [webinf]/config/services.xml
       Started in 412 ms with 1 error and 1 warning
      """,
      """
      Starting Berlioz 0.14.8, Java 17
            Root        /srv/example/webapp
       OK   Mode        production (berlioz.mode)
       OK   Config      [webinf]/config/config-production.xml (9 properties)
       OK   Services    [webinf]/config/services.xml
       OK   Lifecycle   no listeners
       Started successfully in 298 ms
      """).map { block ->
        // The first line has the indent of the block, the others one space more for the gap after the prefix
        block.trimIndent().lines().map { it.removePrefix(" ") }
      }
    val legacy = listOf(
      listOf(rule, "Stopping Berlioz 0.14.8...", "Application Base: /srv/example/webapp/WEB-INF", "Lifecycle: Invoking listeners",
        "(!) Unable to stop Lifecycle listener: IndexListener", "Bye now!", rule),
      listOf(rule, "Starting Berlioz 0.14.8...", "Application base: /srv/example/webapp/WEB-INF",
        "AppData: '/srv/example/appdata'", end("AppData: OK "), "Mode: 'dev'", end("Mode: OK "),
        "(!) Could not find config.xml, config.properties, config-dev.xml or config-dev.properties", end("Config: FAIL "),
        "(!) Could not find services.xml", end("Services: FAIL "), "Lifecycle: OK (No listener)", "Done!", rule),
      listOf(rule, "Starting Berlioz 0.14.8...", "Application base: /srv/example/webapp/WEB-INF",
        "AppData: default to Web application /WEB-INF folder", end("AppData: OK "), "Mode: 'production'", end("Mode: OK "),
        "Services: found services.xml", end("Services: OK "), "Lifecycle: OK (No listener)", "Done!", rule))

    for ((days, name, runs) in listOf(Triple(1, "console", current), Triple(2, "console-legacy", legacy))) {
      val date = LocalDate.now().minusDays(days.toLong())
      val file = dir.resolve("$name.$date.log")
      if (file.exists()) continue
      dir.mkdirs()
      val (stop, problems, start) = runs
      file.bufferedWriter().use { out ->
        fun log(time: String, level: String, message: String) =
          out.write("$date $time [main] ${level.padEnd(5)} o.p.berlioz.servlet.BerliozServlet - $message\n")
        fun berlioz(phase: String, lines: List<String>) = lines.forEach { out.write("[BERLIOZ_$phase] $it\n") }
        log("07:00:00.120", "INFO", "Loaded 42 services")
        // Berlioz does not take the level of the error before it
        log("07:00:01.480", "ERROR", "Generator failed: GetPsmlContent")
        out.write("java.lang.IllegalStateException: index is locked\n")
        out.write("\tat org.pageseeder.berlioz.servlet.BerliozServlet.doGet(BerliozServlet.java:148)\n")
        berlioz("STOP", stop)
        berlioz("INIT", problems)
        // Nor does a line without a level take that of Berlioz
        out.write("A line without a level, printed by a library\n")
        log("07:05:12.007", "WARN", "Slow generator GetPsmlContent: 1250 ms")
        berlioz("INIT", start)
        log("07:10:03.251", "INFO", "Transformed home.psml in 18 ms")
      }
      file.setLastModified(date.atTime(7, 10, 3).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
    }
  }
}

listOf("appRun", "appRunDebug", "appRunWar").forEach { name ->
  tasks.named(name) { dependsOn(devLogSamples, devRequestLogSamples, devConsoleLogSamples) }
}

// Packaged-host tests: an embedded Jetty runs the web application plus the test fixtures of the
// overlay project (a second JAR overlay and a filesystem group stylesheet)

// The cache libraries of the test host (FixtureCacheManagers: EHCache 2 and Caffeine JCache) are
// those of the web application
val warTestHost = tasks.register<War>("warTestHost") {
  description = "Assembles the web application with the JAR overlay and the test fixtures"
  archiveClassifier.set("test-host")
  setClasspath(tasks.war.map { it.classpath!! })
  classpath(overlayProject.tasks.named("fixtureJar"))
  from(overlayProject.file("src/fixtures/webapp"))
}

// Only the test libraries on the classpath: Berlioz also discovers services on parent classloaders
val integrationTest: SourceSet by sourceSets.creating

// The Jetty 12 container (JettyContainer12), compiled for Java 17 as Jetty 12 is, and loaded by name
val jetty12: SourceSet by sourceSets.creating

// The libraries of each container, only on the classpath of the tests that run on it: the core classes of
// Jetty 10 and Jetty 12 have the same names, and Tomcat's JAR brings its own copy of the servlet API
val jetty10Container: Configuration by configurations.creating
val jetty12Container: Configuration by configurations.creating
val tomcat9Container: Configuration by configurations.creating

dependencies {
  "integrationTestImplementation"(platform(libs.junit.bom))
  "integrationTestImplementation"(libs.junit.jupiter)
  "integrationTestCompileOnly"(libs.jetty.webapp)
  "integrationTestCompileOnly"(libs.jetty.plus)
  "integrationTestCompileOnly"(libs.tomcat.embed.core)
  "integrationTestRuntimeOnly"(libs.junit.platform.launcher)

  jetty10Container(libs.jetty.webapp)
  jetty10Container(libs.jetty.plus)
  jetty10Container(libs.jetty.slf4j.impl)

  "jetty12Implementation"(integrationTest.output)
  "jetty12Implementation"(libs.jetty12.ee8.webapp)
  "jetty12Implementation"(libs.jetty12.ee8.plus)
  jetty12Container(libs.jetty12.ee8.webapp)
  jetty12Container(libs.jetty12.ee8.plus)
  jetty12Container(libs.jetty12.slf4j.impl)

  // With JSP, as a Tomcat has it
  tomcat9Container(libs.tomcat.embed.core)
  tomcat9Container(libs.tomcat.embed.jasper)
}

tasks.named<JavaCompile>(jetty12.compileJavaTaskName) {
  options.release.set(17)
}

// The same host without logback: the logging backend of the overlay is optional
val warNoLogbackHost = tasks.register<War>("warNoLogbackHost") {
  description = "Assembles the test host without logback"
  archiveClassifier.set("no-logback-host")
  setClasspath(warTestHost.map { host -> host.classpath!!.filter { !it.name.startsWith("logback-") } })
  from(overlayProject.file("src/fixtures/webapp"))
}

// The same host without any cache library (EHCache, JCache): the cache adapters of the overlay are
// optional (descriptor web-no-cache.xml, without the static caching filter or the cache fixtures)
val cacheLibraries = listOf("ehcache-", "cache-api-", "jcache-", "caffeine-")
val warNoCacheHost = tasks.register<War>("warNoCacheHost") {
  description = "Assembles the test host without cache library"
  archiveClassifier.set("no-cache-host")
  setClasspath(warTestHost.map { host -> host.classpath!!.filter { jar -> cacheLibraries.none { jar.name.startsWith(it) } } })
  from(overlayProject.file("src/fixtures/webapp"))
}

// The minimal host: neither logback nor any cache library (descriptor web-no-cache.xml), and no
// Bastille, which the overlay no longer depends on
val warMinimalHost = tasks.register<War>("warMinimalHost") {
  description = "Assembles the test host without logback or cache library"
  archiveClassifier.set("minimal-host")
  setClasspath(warNoCacheHost.map { host -> host.classpath!!.filter { !it.name.startsWith("logback-") } })
  from(overlayProject.file("src/fixtures/webapp"))
}

// The legacy host mapped by prefix (descriptor web-prefix.xml): no kickstart, which sets up the mappings by extension
val warPrefixHost = tasks.register<War>("warPrefixHost") {
  description = "Assembles the test host without kickstart, for Berlioz mapped by prefix"
  archiveClassifier.set("prefix-host")
  setClasspath(warTestHost.map { host -> host.classpath!!.filter { !it.name.startsWith("pso-berlioz-kickstart-") } })
  from(overlayProject.file("src/fixtures/webapp"))
}

// The self-signed certificate of 127.0.0.1 for the HTTPS connector of the test host (HostExample.CONTAINER)
val testKeystore = tasks.register<Exec>("testKeystore") {
  description = "Creates the keystore of the packaged-host tests"
  val keystore = layout.buildDirectory.file("test-tls/keystore.p12").get().asFile
  outputs.file(keystore)
  val jdk = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(11)) }
  executable = jdk.get().metadata.installationPath.file("bin/keytool").asFile.path
  args("-genkeypair", "-alias", "host", "-keyalg", "RSA", "-keysize", "2048", "-validity", "3650",
      "-dname", "CN=127.0.0.1", "-ext", "san=ip:127.0.0.1", "-storetype", "PKCS12",
      "-keystore", keystore.path, "-storepass", "fixture-secret-keystore", "-keypass", "fixture-secret-keystore")
  doFirst {
    keystore.delete()
    keystore.parentFile.mkdirs()
  }
}

// The container of the packaged-host tests (`-PtestContainer=jetty10` or `tomcat9`): Jetty 12 EE 8, the reference, by default
val testContainer = providers.gradleProperty("testContainer").getOrElse("jetty12")
require(testContainer in listOf("jetty10", "jetty12", "tomcat9")) { "testContainer must be jetty10, jetty12 or tomcat9: $testContainer" }

// The JDK the packaged-host tests run on (`-PtestJdk=21`): Java 17 on Jetty 12, which requires it, Java 11 on
// Jetty 10 and Tomcat 9, the overlay's baseline; newer ones to qualify them
val minimumTestJdk = if (testContainer == "jetty12") 17 else 11
val testJdk = providers.gradleProperty("testJdk").getOrElse(minimumTestJdk.toString()).toInt()
require(testJdk >= minimumTestJdk) { "testJdk must be $minimumTestJdk or later on $testContainer: $testJdk" }

// The test classes and the libraries of the container
val containerClasspath = when (testContainer) {
  "jetty12" -> files(jetty12.output, jetty12Container)
  "tomcat9" -> files(tomcat9Container)
  else -> files(jetty10Container)
}

// The Berlioz version a host's tests expect
val berliozExpected = if (testBerlioz == "latest") libs.versions.latest.berlioz else libs.versions.berlioz.asProvider()

fun Test.runOnHost(war: Provider<RegularFile>, berliozVersion: Provider<String> = berliozExpected) {
  group = "verification"
  testClassesDirs = integrationTest.output.classesDirs
  classpath = integrationTest.runtimeClasspath + containerClasspath
  // Not tests, and only the classes of one container can be loaded
  exclude("**/JettyContainer*", "**/TomcatContainer*")
  useJUnitPlatform()
  javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(testJdk)) })
  // An input, so that the tests run again when the web application changes
  inputs.file(war)
  systemProperty("bzadmin.war", war.get().asFile.path)
  systemProperty("bzadmin.version", version.toString())
  systemProperty("bzadmin.frontend.version", frontendVersion)
  systemProperty("bzadmin.java.expected", testJdk.toString())
  systemProperty("bzadmin.container", testContainer)
  systemProperty("bzadmin.berlioz.expected", berliozVersion.get())
  systemProperty("berlioz.mode", "test")
  // Disposable log directory (logback-test.xml in the fixtures), and a sensitive system property
  val logs = layout.buildDirectory.dir("test-logs/$name").get().asFile
  doFirst { delete(logs) }
  systemProperty("bzadmin.test.logs", logs.path)
  systemProperty("fixture.database.password", "fixture-secret-system-property")
  systemProperty("fixture.database.url", "jdbc:postgresql://fixture:fixture-secret-url@db/app?user=fixture&password=fixture-secret-query")
  // Redacted by value only: a token as user information, a parameter after whitespace (Berlioz 0.14.6)
  systemProperty("fixture.repository", "https://fixture-secret-token@example.org/org/repo.git")
  systemProperty("fixture.options", "host=db password=fixture-secret-option region=eu")
  dependsOn(testKeystore)
  systemProperty("bzadmin.test.keystore", testKeystore.get().outputs.files.singleFile.path)
}

val hostTest = tasks.register<Test>("hostTest") {
  description = "Runs the packaged-host tests (Java 17, Jetty 12 EE 8 and the latest Berlioz, or -PtestJdk, -PtestContainer and -PtestBerlioz; Java 11 on Jetty 10 and Tomcat 9)"
  runOnHost(warTestHost.flatMap { it.archiveFile })
  systemProperty("bzadmin.fixtures.output", layout.buildDirectory.dir("test-fixtures").get().asFile.path)
  val noLogback = warNoLogbackHost.flatMap { it.archiveFile }
  inputs.file(noLogback)
  systemProperty("bzadmin.war.no-logback", noLogback.get().asFile.path)
  val noCache = warNoCacheHost.flatMap { it.archiveFile }
  inputs.file(noCache)
  systemProperty("bzadmin.war.no-cache", noCache.get().asFile.path)
  val minimal = warMinimalHost.flatMap { it.archiveFile }
  inputs.file(minimal)
  systemProperty("bzadmin.war.minimal", minimal.get().asFile.path)
  val prefix = warPrefixHost.flatMap { it.archiveFile }
  inputs.file(prefix)
  systemProperty("bzadmin.war.prefix", prefix.get().asFile.path)
}

// Release qualification: the same tests on a host whose libraries a separate consumer build
// resolved from the staged artifacts (no mavenLocal(), no project dependency)

val stagingRepo = rootProject.layout.buildDirectory.dir("staging-repo")
val stagedLibraries = layout.buildDirectory.dir("staged-host/lib")

val stagedHostLibraries = tasks.register<GradleBuild>("stagedHostLibraries") {
  description = "Resolves the libraries of a host from the staged overlay, in a separate consumer build"
  dependsOn(overlayProject.tasks.named("publishMavenPublicationToStagingRepository"))
  dir = overlayProject.file("src/fixtures/consumer")
  tasks = listOf("hostLibraries")
  startParameter.projectProperties = mapOf(
      "stagingRepo" to stagingRepo.get().asFile.path,
      "bzadminVersion" to version.toString(),
      "into" to stagedLibraries.get().asFile.path)
}

val warStagedHost = tasks.register<War>("warStagedHost") {
  description = "Assembles the test host with the libraries resolved from the staged overlay"
  archiveClassifier.set("staged-host")
  dependsOn(stagedHostLibraries)
  setClasspath(files(sourceSets.main.map { it.output }, fileTree(stagedLibraries), overlayProject.tasks.named("fixtureJar")))
  from(overlayProject.file("src/fixtures/webapp"))
}

tasks.register<Test>("hostTestStaged") {
  description = "Runs the packaged-host tests against the staged overlay (Java 17 and Jetty 12 EE 8, or -PtestJdk and -PtestContainer; Java 11 on Jetty 10 and Tomcat 9)"
  // The consumer declares the minimum Berlioz, which a host that declares only the overlay gets
  runOnHost(warStagedHost.flatMap { it.archiveFile }, libs.versions.berlioz.asProvider())
  val staged = stagingRepo.get().dir("org/pageseeder/berlioz/pso-bzadmin/$version").asFile
  systemProperty("bzadmin.staged.jar", staged.resolve("pso-bzadmin-$version.jar").path)
  // A snapshot is published under the timestamp of its latest build, from the Maven metadata
  if (version.toString().endsWith("-SNAPSHOT")) doFirst {
    val metadata = staged.resolve("maven-metadata.xml").readText()
    val timestamp = Regex("<timestamp>([^<]+)</timestamp>").find(metadata)!!.groupValues[1]
    val build = Regex("<buildNumber>([^<]+)</buildNumber>").find(metadata)!!.groupValues[1]
    val snapshot = version.toString().removeSuffix("-SNAPSHOT") + "-$timestamp-$build"
    systemProperty("bzadmin.staged.jar", staged.resolve("pso-bzadmin-$snapshot.jar").path)
  }
}

tasks.check {
  dependsOn(hostTest)
}

// Nullness contracts apply to every Java source set, including tests and host fixtures.
sourceSets.configureEach {
  dependencies.add(compileOnlyConfigurationName, libs.jspecify)
}
