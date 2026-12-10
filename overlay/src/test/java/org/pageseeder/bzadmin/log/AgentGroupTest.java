package org.pageseeder.bzadmin.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The groups of User Agents.
 */
final class AgentGroupTest {

  @ParameterizedTest
  @CsvSource(delimiter = '|', value = {
      "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36 | Chrome 120 on macOS | browser",
      "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0 | Edge 131 on Windows | browser",
      "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36 OPR/115.0.0.0 | Opera 115 on Windows | browser",
      "Mozilla/5.0 (X11; Ubuntu; Linux x86_64; rv:133.0) Gecko/20100101 Firefox/133.0 | Firefox 133 on Linux | browser",
      "Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Mobile/15E148 Safari/604.1 | Safari 18 on iOS | browser",
      "Mozilla/5.0 (iPad; CPU OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) CriOS/120.0.6099.119 Mobile/15E148 Safari/604.1 | Chrome 120 on iPadOS | browser",
      "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.6 Safari/605.1.15 | Safari 17 on macOS | browser",
      "Mozilla/5.0 (Linux; Android 14; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) SamsungBrowser/26.0 Chrome/122.0.0.0 Mobile Safari/537.36 | Samsung Internet 26 on Android | browser",
      "Mozilla/5.0 (Linux; Android 10; CUBOT X30) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/119.0.0.0 Mobile Safari/537.36 | Chrome 119 on Android | browser",
      "Mozilla/5.0 (Windows NT 10.0; WOW64; Trident/7.0; rv:11.0) like Gecko | Internet Explorer 11 on Windows | browser",
      "Mozilla/5.0 (X11; CrOS x86_64 14541.0.0) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36 | Chrome 120 on ChromeOS | browser",
      "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html) | Googlebot | bot",
      "Mozilla/5.0 (Linux; Android 6.0.1; Nexus 5X Build/MMB29P) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.69 Mobile Safari/537.36 (compatible; Googlebot/2.1; +http://www.google.com/bot.html) | Googlebot | bot",
      "Mozilla/5.0 (compatible; bingbot/2.0; +http://www.bing.com/bingbot.htm) | Bingbot | bot",
      "Mozilla/5.0 AppleWebKit/537.36 (KHTML, like Gecko; compatible; ClaudeBot/1.0; +claudebot@anthropic.com) | ClaudeBot | bot",
      "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php) | Facebook | bot",
      "Mozilla/5.0 (compatible; SeekportBot; +https://bot.seekport.com) | SeekportBot | bot",
      "Mozilla/5.0 (compatible; Example-Crawler/2.0) | Example-Crawler | bot",
      "Mozilla/5.0 (compatible; Monitor/1.0; +https://monitor.example.org) | Other bot | bot",
      "curl/8.4.0 | curl | tool",
      "Wget/1.21.4 | Wget | tool",
      "python-requests/2.31.0 | Python Requests | tool",
      "Go-http-client/1.1 | Go | tool",
      "Java/17.0.2 | Java | tool",
      "Apache-HttpClient/4.5.14 (Java/17.0.9) | Apache HttpClient | tool",
      "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) HeadlessChrome/120.0.0.0 Safari/537.36 | Headless Chrome | tool",
      "MyApp/1.2 (build 34) | MyApp | other",
      "Mozilla/5.0 | Other browser | other",
      "!!! | Other | other",
      "- | - | none"})
  void groupsAUserAgent(String agent, String label, String kind) {
    AgentGroup group = AgentGroup.of(agent);
    assertEquals(label, group.label, agent);
    assertEquals(kind, group.kind.id(), agent);
  }

  @Test
  void groupsNoUserAgent() {
    assertSame(AgentGroup.NONE, AgentGroup.of(null));
    assertSame(AgentGroup.NONE, AgentGroup.of(" "));
  }

  @Test
  void keepsTheGroupsMet() {
    AgentGroup.Cache cache = new AgentGroup.Cache();
    AgentGroup group = cache.of("curl/8.4.0");
    assertSame(group, cache.of("curl/8.4.0"));
    for (int i = 0; i < AgentGroup.Cache.MAX_SIZE + 1; i++) assertEquals("MyApp", cache.of("MyApp/" + i).label);
  }

}
