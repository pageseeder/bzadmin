package org.pageseeder.bzadmin.log;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

/**
 * The group of a User Agent, so that the requests of many User Agent strings read as a few groups:
 * a browser by its name, major version and system ({@code Chrome 120 on macOS}), a crawler or
 * monitor by its name ({@code Googlebot}), a tool or library by its name ({@code curl}), otherwise
 * the first product of the string.
 *
 * <p>The rules are heuristics on the tokens browsers and robots commonly send, not a database of
 * User Agents: a string that claims to be a browser is grouped as that browser.
 */
final class AgentGroup {

  /** The kinds of groups. */
  enum Kind {

    /** A web browser. */
    BROWSER,

    /** A crawler, a preview fetcher, a monitor or another robot. */
    BOT,

    /** A command-line tool, an HTTP library or a headless browser. */
    TOOL,

    /** Grouped by the first product of the string. */
    OTHER,

    /** No User Agent ({@code -}). */
    NONE;

    String id() {
      return name().toLowerCase(Locale.ROOT);
    }
  }

  /** The group of the requests without a User Agent. */
  static final AgentGroup NONE = new AgentGroup("-", Kind.NONE);

  /** The most characters of the name of a group taken from the string. */
  private static final int NAME_LENGTH = 48;

  final String label;

  final Kind kind;

  private AgentGroup(String label, Kind kind) {
    this.label = label;
    this.kind = kind;
  }

  /** The group of the HTTP libraries for Node.js. */
  private static final String NODE_JS = "Node.js";

  /** Robots by a token of their User Agent, the first that matches, ignoring case. */
  private static final String[][] BOTS = {
      {"googlebot", "Googlebot"},
      {"google-inspectiontool", "Google Inspection Tool"},
      {"adsbot-google", "Google AdsBot"},
      {"mediapartners-google", "Google AdSense"},
      {"googleother", "GoogleOther"},
      {"google-extended", "Google-Extended"},
      {"feedfetcher-google", "Google Feedfetcher"},
      {"storebot-google", "Google StoreBot"},
      {"bingbot", "Bingbot"},
      {"bingpreview", "Bing Preview"},
      {"adidxbot", "Bing AdIdxBot"},
      {"yahoo! slurp", "Yahoo Slurp"},
      {"duckduckbot", "DuckDuckBot"},
      {"duckassistbot", "DuckAssistBot"},
      {"baiduspider", "Baiduspider"},
      {"yandex", "YandexBot"},
      {"applebot", "Applebot"},
      {"facebookexternalhit", "Facebook"},
      {"facebookcatalog", "Facebook"},
      {"meta-externalagent", "Meta"},
      {"meta-externalfetcher", "Meta"},
      {"twitterbot", "Twitterbot"},
      {"linkedinbot", "LinkedInBot"},
      {"slackbot", "Slackbot"},
      {"slack-imgproxy", "Slackbot"},
      {"discordbot", "Discordbot"},
      {"telegrambot", "TelegramBot"},
      {"whatsapp", "WhatsApp"},
      {"skypeuripreview", "Skype"},
      {"pinterestbot", "Pinterestbot"},
      {"redditbot", "Redditbot"},
      {"gptbot", "GPTBot"},
      {"chatgpt-user", "ChatGPT-User"},
      {"oai-searchbot", "OAI-SearchBot"},
      {"claudebot", "ClaudeBot"},
      {"claude-user", "Claude-User"},
      {"claude-searchbot", "Claude-SearchBot"},
      {"anthropic-ai", "Anthropic"},
      {"perplexitybot", "PerplexityBot"},
      {"perplexity-user", "Perplexity-User"},
      {"ccbot", "CCBot"},
      {"bytespider", "Bytespider"},
      {"amazonbot", "Amazonbot"},
      {"ahrefsbot", "AhrefsBot"},
      {"ahrefssiteaudit", "AhrefsBot"},
      {"semrushbot", "SemrushBot"},
      {"siteauditbot", "SemrushBot"},
      {"mj12bot", "MJ12bot"},
      {"dotbot", "DotBot"},
      {"petalbot", "PetalBot"},
      {"blexbot", "BLEXBot"},
      {"dataforseobot", "DataForSeoBot"},
      {"seznambot", "SeznamBot"},
      {"qwantbot", "Qwantbot"},
      {"screaming frog", "Screaming Frog"},
      {"uptimerobot", "UptimeRobot"},
      {"pingdom", "Pingdom"},
      {"statuscake", "StatusCake"},
      {"site24x7", "Site24x7"},
      {"datadog", "Datadog"},
      {"newrelicpinger", "New Relic"},
      {"elb-healthchecker", "AWS ELB health check"},
      {"kube-probe", "Kubernetes probe"},
      {"googlehc", "Google health check"},
      {"censysinspect", "Censys"},
      {"expanse", "Expanse"},
      {"zgrab", "ZGrab"},
      {"nmap", "Nmap"},
      {"masscan", "Masscan"},
      {"nuclei", "Nuclei"},
  };

  /** Tools and libraries by a token of their User Agent, the first that matches, ignoring case. */
  private static final String[][] TOOLS = {
      {"headlesschrome", "Headless Chrome"},
      {"phantomjs", "PhantomJS"},
      {"curl/", "curl"},
      {"wget/", "Wget"},
      {"httpie/", "HTTPie"},
      {"postmanruntime", "Postman"},
      {"insomnia/", "Insomnia"},
      {"python-requests", "Python Requests"},
      {"python-urllib", "Python urllib"},
      {"python-httpx", "Python HTTPX"},
      {"aiohttp", "Python aiohttp"},
      {"scrapy", "Scrapy"},
      {"go-http-client", "Go"},
      {"okhttp", "OkHttp"},
      {"apache-httpclient", "Apache HttpClient"},
      {"java-http-client", "Java"},
      {"java/", "Java"},
      {"jetty/", "Jetty"},
      {"node-fetch", NODE_JS},
      {"undici", NODE_JS},
      {"axios/", "Axios"},
      {"got (", NODE_JS},
      {"guzzlehttp", "PHP Guzzle"},
      {"php/", "PHP"},
      {"libwww-perl", "Perl"},
      {"ruby", "Ruby"},
      {"faraday", "Ruby"},
      {"dart:io", "Dart"},
      {"dart/", "Dart"},
      {"reqwest", "Rust"},
      {"powershell", "PowerShell"},
      {"winhttp", "WinHTTP"},
      {"microsoft-webdav", "Microsoft WebDAV"},
      {"microsoft office", "Microsoft Office"},
      {"cfnetwork", "Apple CFNetwork"},
      {"dalvik/", "Android app"},
  };

  /** Browsers by their product token and version, the first that matches. */
  private static final Object[][] BROWSERS = {
      {Pattern.compile("\\bEdg(?:e|A|iOS)?/(\\d+)"), "Edge"},
      {Pattern.compile("\\b(?:OPR|Opera)/(\\d+)"), "Opera"},
      {Pattern.compile("\\bSamsungBrowser/(\\d+)"), "Samsung Internet"},
      {Pattern.compile("\\bYaBrowser/(\\d+)"), "Yandex Browser"},
      {Pattern.compile("\\bVivaldi/(\\d+)"), "Vivaldi"},
      {Pattern.compile("\\bUCBrowser/(\\d+)"), "UC Browser"},
      {Pattern.compile("\\b(?:Firefox|FxiOS)/(\\d+)"), "Firefox"},
      {Pattern.compile("\\b(?:CriOS|Chrome)/(\\d+)"), "Chrome"},
      {Pattern.compile("\\bVersion/(\\d++)[.\\d]*+(?: Mobile/\\w++)? Safari/"), "Safari"},
      {Pattern.compile("\\bMSIE (\\d+)"), "Internet Explorer"},
      {Pattern.compile("\\bTrident/7\\.0;.*\\brv:(\\d+)"), "Internet Explorer"},
  };

  /** A name in the string that says it is a robot, such as {@code SeekportBot}. */
  private static final Pattern BOT_NAME = Pattern.compile("([a-z][\\w.-]*?(?:bot|spider|crawler))(?![\\w.-])", Pattern.CASE_INSENSITIVE);

  /** The first product of the string: {@code MyApp/1.2}. */
  private static final Pattern PRODUCT = Pattern.compile("^\\s*([A-Za-z][\\w.+-]*)");

  /**
   * @param agent The User Agent as logged, {@code -} for none.
   * @return its group.
   */
  static AgentGroup of(@Nullable String agent) {
    if (agent == null) return NONE;
    String ua = agent.trim();
    if (ua.isEmpty() || "-".equals(ua)) return NONE;
    String lower = ua.toLowerCase(Locale.ROOT);
    AgentGroup group = known(lower, BOTS, Kind.BOT);
    if (group == null) group = known(lower, TOOLS, Kind.TOOL);
    if (group == null) group = robot(ua, lower);
    if (group == null) group = browser(ua);
    return group != null ? group : product(ua);
  }

  /** @return the group of the first token of the list in the lower-case string, or {@code null}. */
  private static @Nullable AgentGroup known(String lower, String[][] tokens, Kind kind) {
    for (String[] token : tokens) {
      if (lower.contains(token[0])) return new AgentGroup(token[1], kind);
    }
    return null;
  }

  /**
   * A robot names itself with a product, such as {@code SeekportBot/1.0}, or with a link to its page
   * after a plus sign; a word ending in "bot" alone, such as a phone model, is not enough.
   *
   * @return the group of a robot not in the list, or {@code null}.
   */
  private static @Nullable AgentGroup robot(String ua, String lower) {
    Matcher bot = BOT_NAME.matcher(ua);
    boolean named = bot.find();
    boolean link = lower.contains("+http") || (named && lower.contains("compatible;"));
    if (named && (link || bot.end() < ua.length() && ua.charAt(bot.end()) == '/')) {
      return new AgentGroup(RequestStats.cut(bot.group(1), NAME_LENGTH), Kind.BOT);
    }
    return link ? new AgentGroup("Other bot", Kind.BOT) : null;
  }

  /** @return the group of a browser by its name, major version and system, or {@code null}. */
  private static @Nullable AgentGroup browser(String ua) {
    for (Object[] browser : BROWSERS) {
      Matcher m = ((Pattern) browser[0]).matcher(ua);
      if (m.find()) {
        String system = system(ua);
        return new AgentGroup(browser[1] + " " + m.group(1) + (system != null ? " on " + system : ""), Kind.BROWSER);
      }
    }
    return null;
  }

  /** @return the group of the first product of the string. */
  private static AgentGroup product(String ua) {
    Matcher m = PRODUCT.matcher(ua);
    if (!m.find()) return new AgentGroup("Other", Kind.OTHER);
    String product = m.group(1);
    if ("mozilla".equalsIgnoreCase(product)) return new AgentGroup("Other browser", Kind.OTHER);
    return new AgentGroup(RequestStats.cut(product, NAME_LENGTH), Kind.OTHER);
  }

  /** @return the operating system of a browser, or {@code null} when not known. */
  private static @Nullable String system(String ua) {
    if (ua.contains("Windows Phone")) return "Windows Phone";
    if (ua.contains("Windows")) return "Windows";
    if (ua.contains("Android")) return "Android";
    if (ua.contains("iPhone") || ua.contains("iPod")) return "iOS";
    if (ua.contains("iPad")) return "iPadOS";
    if (ua.contains("CrOS")) return "ChromeOS";
    if (ua.contains("Macintosh") || ua.contains("Mac OS X")) return "macOS";
    if (ua.contains("Linux") || ua.contains("X11")) return "Linux";
    return null;
  }

  @Override
  public String toString() {
    return this.label;
  }

  /**
   * The groups of the User Agents met, so that a User Agent repeated over many lines is grouped once.
   * Not thread-safe: one per analysis.
   */
  static final class Cache {

    /** The most User Agents kept: the cache is cleared when full. */
    static final int MAX_SIZE = 4096;

    private final Map<String, AgentGroup> groups = new HashMap<>();

    AgentGroup of(@Nullable String agent) {
      if (agent == null) return NONE;
      AgentGroup group = this.groups.get(agent);
      if (group == null) {
        group = AgentGroup.of(agent);
        if (this.groups.size() >= MAX_SIZE) this.groups.clear();
        this.groups.put(agent, group);
      }
      return group;
    }
  }

}
