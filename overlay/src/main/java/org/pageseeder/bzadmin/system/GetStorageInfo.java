package org.pageseeder.bzadmin.system;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.GlobalSettings;
import org.pageseeder.berlioz.content.Generator;
import org.pageseeder.berlioz.content.Request;
import org.pageseeder.berlioz.content.Response;
import org.pageseeder.berlioz.output.OutputWriter;
import org.pageseeder.berlioz.output.OutputWriter.ContextOption;
import org.pageseeder.bzadmin.access.AdminGuard;
import org.pageseeder.bzadmin.access.AdminPermission;
import org.pageseeder.bzadmin.log.LogFiles;

/**
 * The space on the volumes that hold the folders an application writes to, grouped by volume and
 * named by role, never by path.
 *
 * <p>Roles, in order:
 * <ul>
 *   <li>{@code application}: the public folder of the web application, with {@code WEB-INF};</li>
 *   <li>{@code appdata}: the application data folder of Berlioz, when it has one;</li>
 *   <li>{@code logs}: the directories and files of the log files ({@link LogFiles}: the property
 *     {@value LogFiles#PROPERTY}, else the file appenders of the logging framework);</li>
 *   <li>{@code temp}: the temporary folder of the JVM ({@code java.io.tmpdir}).</li>
 * </ul>
 *
 * <pre>{@code
 * <storage>
 *   <volume type="ext4" total="34359738368" usable="12884901888" free="14602888806">
 *     <location role="application"/>
 *     <location role="temp"/>
 *   </volume>
 *   <volume type="nfs" usable="1400000000000">
 *     <location role="appdata"/>
 *   </volume>
 *   <location role="logs" status="unavailable"/>
 * </storage>
 * }</pre>
 *
 * <p>Locations on the same volume (the same {@link FileStore}) are listed in that volume, each role
 * once. A location that is not on a volume has a {@code status}: {@code not-configured} (Berlioz has
 * no application data folder, or the JVM no temporary folder), {@code unknown} (the logging
 * framework does not tell where its files are) or {@code unavailable} (the folder is missing or
 * cannot be read).
 *
 * <p>Sizes in bytes. {@code usable} is the space this JVM can write ({@link FileStore#getUsableSpace()}),
 * which excludes the space reserved for the system; {@code free} counts it. A value the file system
 * does not report plausibly (none, more than 1 EiB, or space beyond the total) is absent, never zero:
 * some network and FUSE file systems report no total, or an arbitrary one. The type is the one the
 * operating system reports ({@code ext4}, {@code xfs}, {@code nfs}, {@code overlay},
 * {@code tmpfs}...); the device name is not reported. Quotas are not visible to the JVM.
 *
 * <p>In JSON: {@code {"volumes": [{"type": "ext4", "total": ..., "usable": ..., "free": ...,
 * "locations": [{"role": "application"}]}], "locations": [{"role": "logs", "status": "unavailable"}]}}.
 *
 * <p>Reads the file system on every call, without walking any folder.
 *
 * @author Christophe Lauret
 * @version 0.14.2
 */
public final class GetStorageInfo implements Generator {

  /** Larger values are not plausible for a volume (1 EiB). */
  static final long IMPLAUSIBLE = 1L << 60;

  @Override
  public Response generate(Request req, OutputWriter out) {
    if (!AdminGuard.allows(req, AdminPermission.VIEW)) return AdminGuard.denied(req, out);
    write(locations(req.getEnvironment().getPublicFolder()), Volumes.PLATFORM, out);
    return Response.ok();
  }

  /**
   * @param application The public folder of the web application.
   * @return the locations of every role, in order.
   */
  static List<Location> locations(@Nullable File application) {
    List<Location> locations = new ArrayList<>();
    locations.add(Location.of("application", application));
    locations.add(Location.of("appdata", GlobalSettings.getAppData()));
    List<Path> logs = LogFiles.fromSettings().sources();
    if (logs.isEmpty()) locations.add(new Location("logs", null, "unknown"));
    for (Path log : logs) locations.add(new Location("logs", log, null));
    locations.add(Location.of("temp", System.getProperty("java.io.tmpdir")));
    return locations;
  }

  /**
   * @param locations The locations, in order.
   * @param volumes   Finds the volume of a location.
   * @param out       Where the storage is written.
   */
  static void write(List<Location> locations, Volumes volumes, OutputWriter out) {
    Map<Object, Volume> found = new LinkedHashMap<>();
    Map<Object, Set<String>> roles = new LinkedHashMap<>();
    // The roles not on a volume, each status once
    Map<String, Set<String>> missing = new LinkedHashMap<>();
    for (Location location : locations) {
      Volume volume = location.status == null ? find(volumes, location.path) : null;
      if (volume != null) {
        found.putIfAbsent(volume.key, volume);
        roles.computeIfAbsent(volume.key, key -> new LinkedHashSet<>()).add(location.role);
      } else {
        String status = location.status != null ? location.status : "unavailable";
        missing.computeIfAbsent(location.role, key -> new LinkedHashSet<>()).add(status);
      }
    }
    out.startObject("storage");
    out.startArray("volumes", ContextOption.JSON_ONLY);
    for (Volume volume : found.values()) {
      writeVolume(volume, roles.get(volume.key), out);
    }
    out.endArray();
    writeMissing(missing, out);
    out.endObject();
  }

  private static void writeVolume(Volume volume, Set<String> roles, OutputWriter out) {
    out.startObject("volume");
    if (!volume.type.isEmpty()) out.field("type", volume.type);
    if (hasConsistentTotal(volume)) out.field("total", volume.total);
    if (plausible(volume.usable)) out.field("usable", volume.usable);
    if (plausible(volume.free)) out.field("free", volume.free);
    out.startArray("locations", ContextOption.JSON_ONLY);
    for (String role : roles) {
      out.startObject("location");
      out.field("role", role);
      out.endObject();
    }
    out.endArray();
    out.endObject();
  }

  private static void writeMissing(Map<String, Set<String>> missing, OutputWriter out) {
    out.startArray("locations", ContextOption.JSON_ONLY);
    for (Map.Entry<String, Set<String>> role : missing.entrySet()) {
      for (String status : role.getValue()) {
        out.startObject("location");
        out.field("role", role.getKey());
        out.field("status", status);
        out.endObject();
      }
    }
    out.endArray();
  }

  /** A total is written when plausible and no smaller than the usable and free space. */
  private static boolean hasConsistentTotal(Volume volume) {
    return volume.total > 0 && volume.total < IMPLAUSIBLE
        && volume.usable <= volume.total && volume.free <= volume.total;
  }

  private static boolean plausible(long bytes) {
    return bytes >= 0 && bytes < IMPLAUSIBLE;
  }

  private static @Nullable Volume find(Volumes volumes, @Nullable Path path) {
    if (path == null) return null;
    try {
      return volumes.find(path);
    } catch (IOException | SecurityException | UnsupportedOperationException ex) {
      return null;
    }
  }

  /** A folder or file with its role, or the reason it has none. */
  static final class Location {

    final String role;

    final @Nullable Path path;

    /** {@code not-configured} or {@code unknown}, or {@code null} with a path. */
    final @Nullable String status;

    Location(String role, @Nullable Path path, @Nullable String status) {
      this.role = role;
      this.path = path;
      this.status = status;
    }

    static Location of(String role, @Nullable File file) {
      return file != null ? new Location(role, file.toPath(), null) : new Location(role, null, "not-configured");
    }

    static Location of(String role, @Nullable String path) {
      if (path == null || path.isBlank()) return new Location(role, null, "not-configured");
      try {
        return new Location(role, Path.of(path), null);
      } catch (InvalidPathException ex) {
        return new Location(role, null, "unavailable");
      }
    }

  }

  /** A volume and its space, read once. */
  static final class Volume {

    /** Equal for the locations on the same volume. */
    final Object key;

    final String type;

    final long total;

    final long usable;

    final long free;

    Volume(Object key, String type, long total, long usable, long free) {
      this.key = key;
      this.type = type;
      this.total = total;
      this.usable = usable;
      this.free = free;
    }

  }

  /** Finds the volume of a path. */
  @FunctionalInterface
  interface Volumes {

    /** The file stores of the platform, following links to the folder they point to. */
    Volumes PLATFORM = path -> {
      FileStore store = Files.getFileStore(path.toRealPath());
      return new Volume(store, store.type(), store.getTotalSpace(), store.getUsableSpace(), store.getUnallocatedSpace());
    };

    /**
     * @param path A folder or file.
     * @return its volume.
     * @throws IOException when it is missing or cannot be read.
     */
    Volume find(Path path) throws IOException;

  }

}
