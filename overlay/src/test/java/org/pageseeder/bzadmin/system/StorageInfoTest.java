package org.pageseeder.bzadmin.system;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pageseeder.berlioz.output.JsonOutputAdapter;
import org.pageseeder.berlioz.output.OutputWriter;
import org.pageseeder.berlioz.output.XmlOutputAdapter;
import org.pageseeder.bzadmin.system.GetStorageInfo.Location;
import org.pageseeder.bzadmin.system.GetStorageInfo.Volume;
import org.pageseeder.bzadmin.system.GetStorageInfo.Volumes;

/**
 * The storage: locations grouped by volume and named by role, never by path; values that the file
 * system does not report plausibly are absent, never zero.
 */
final class StorageInfoTest {

  private static final Volume ROOT = new Volume("root", "ext4", 32_000_000_000L, 12_000_000_000L, 13_600_000_000L);

  private static final Volume DATA = new Volume("data", "nfs", 2_000_000_000_000L, 1_400_000_000_000L, 1_400_000_000_000L);

  @Test
  void groupsTheLocationsByVolume() {
    Volumes volumes = fake(Map.of("/app", ROOT, "/tmp", ROOT, "/data", DATA, "/data/logs", DATA, "/data/audit", DATA));
    String xml = xml(out -> GetStorageInfo.write(List.of(
        location("application", "/app"), location("appdata", "/data"),
        location("logs", "/data/logs"), location("logs", "/data/audit"), location("temp", "/tmp")), volumes, out));
    assertEquals("<storage>"
        + "<volume type=\"ext4\" total=\"32000000000\" usable=\"12000000000\" free=\"13600000000\"><location role=\"application\"/><location role=\"temp\"/></volume>"
        + "<volume type=\"nfs\" total=\"2000000000000\" usable=\"1400000000000\" free=\"1400000000000\"><location role=\"appdata\"/><location role=\"logs\"/></volume>"
        + "</storage>", xml);
  }

  @Test
  void reportsTheLocationsNotOnAVolume() {
    Volumes volumes = fake(Map.of("/app", ROOT, "/logs", DATA));
    String xml = xml(out -> GetStorageInfo.write(List.of(
        location("application", "/app"), new Location("appdata", null, "not-configured"),
        location("logs", "/logs"), location("logs", "/missing"), location("logs", "/gone"),
        new Location("temp", null, "not-configured")), volumes, out));
    assertEquals("<storage>"
        + "<volume type=\"ext4\" total=\"32000000000\" usable=\"12000000000\" free=\"13600000000\"><location role=\"application\"/></volume>"
        + "<volume type=\"nfs\" total=\"2000000000000\" usable=\"1400000000000\" free=\"1400000000000\"><location role=\"logs\"/></volume>"
        + "<location role=\"appdata\" status=\"not-configured\"/>"
        + "<location role=\"logs\" status=\"unavailable\"/>"
        + "<location role=\"temp\" status=\"not-configured\"/>"
        + "</storage>", xml);
  }

  @Test
  void leavesImplausibleValuesAbsent() {
    Volume none = new Volume("fuse", "fuse.s3fs", 0, GetStorageInfo.IMPLAUSIBLE, -1);
    Volume beyond = new Volume("odd", "", 1_000, 2_000, 500);
    String xml = xml(out -> GetStorageInfo.write(List.of(location("appdata", "/s3"), location("logs", "/odd")),
        fake(Map.of("/s3", none, "/odd", beyond)), out));
    assertEquals("<storage>"
        + "<volume type=\"fuse.s3fs\"><location role=\"appdata\"/></volume>"
        + "<volume usable=\"2000\" free=\"500\"><location role=\"logs\"/></volume>"
        + "</storage>", xml);
  }

  @Test
  void writesArraysInJson() {
    StringWriter text = new StringWriter();
    try (JsonOutputAdapter out = new JsonOutputAdapter(text)) {
      GetStorageInfo.write(List.of(location("application", "/app"), new Location("logs", null, "unknown")),
          fake(Map.of("/app", ROOT)), out);
    }
    String json = text.toString().replaceAll("\\s", "");
    assertTrue(json.contains("\"volumes\":[{\"type\":\"ext4\""), json);
    assertTrue(json.contains("\"locations\":[{\"role\":\"application\"}]"), json);
    assertTrue(json.contains("\"locations\":[{\"role\":\"logs\",\"status\":\"unknown\"}]"), json);
  }

  @Test
  void readsThePlatformVolumesWithoutPaths(@TempDir Path dir) throws IOException {
    Path app = Files.createDirectory(dir.resolve("app"));
    Path logs = Files.createDirectory(dir.resolve("logs"));
    Path log = Files.writeString(logs.resolve("app.log"), "line");
    String xml = xml(out -> GetStorageInfo.write(List.of(
        new Location("application", app, null), new Location("logs", logs, null), new Location("logs", log, null),
        new Location("temp", dir.resolve("missing"), null)), Volumes.PLATFORM, out));
    // The same volume for all, each role once
    assertEquals(1, xml.split("<volume", -1).length - 1, xml);
    assertTrue(xml.contains("<location role=\"application\"/><location role=\"logs\"/></volume>"), xml);
    assertTrue(xml.contains("<location role=\"temp\" status=\"unavailable\"/>"), xml);
    int volume = xml.indexOf("<volume");
    String tag = xml.substring(volume, xml.indexOf('>', volume));
    assertTrue(Pattern.compile(" usable=\"\\d+\"").matcher(tag).find(), xml);
    assertFalse(xml.contains(dir.toString()), xml);
  }

  @Test
  void parsesTheTemporaryFolder() {
    assertEquals("not-configured", Location.of("temp", (String) null).status);
    assertEquals("not-configured", Location.of("temp", " ").status);
    assertEquals(Path.of("/var/tmp"), Location.of("temp", "/var/tmp").path);
  }

  private static Location location(String role, String path) {
    return new Location(role, Path.of(path), null);
  }

  private static Volumes fake(Map<String, Volume> volumes) {
    return path -> {
      Volume volume = volumes.get(path.toString().replace('\\', '/'));
      if (volume == null) throw new NoSuchFileException(path.toString());
      return volume;
    };
  }

  private static String xml(java.util.function.Consumer<OutputWriter> write) {
    StringWriter text = new StringWriter();
    XmlOutputAdapter out = new XmlOutputAdapter(text);
    write.accept(out);
    out.close();
    return text.toString().replaceAll(">\\s+<", "><").trim();
  }

}
