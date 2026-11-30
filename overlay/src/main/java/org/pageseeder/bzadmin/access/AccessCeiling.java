package org.pageseeder.bzadmin.access;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.GlobalSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The limit that the global property {@value #PROPERTY} puts on the access granted by the host.
 *
 * <p>It never grants a permission. {@link #OPERATE}, the default, keeps the access granted;
 * {@link #VIEW} removes {@link AdminPermission#OPERATE}; {@link #OFF} removes every permission,
 * and the admin services answer 404. The value is trimmed and compared in lower case; any other
 * value, including an empty one, is {@link #OFF}, reported once as a warning.
 *
 * @author Christophe Lauret
 * @version 0.14.2
 * @since 0.14.2
 */
public enum AccessCeiling {

  /** No access: the admin services answer 404. */
  OFF,

  /** Reads only: every operation is refused. */
  VIEW,

  /** The access granted by the host, unchanged. */
  OPERATE;

  /** The global property setting the ceiling, preferably in mode-specific configuration. */
  public static final String PROPERTY = "berlioz.admin.access";

  /** The longest invalid value repeated in the warning. */
  private static final int MAX_REPORTED = 64;

  private static final Logger LOGGER = LoggerFactory.getLogger(AccessCeiling.class);

  /** The last invalid value reported, so that a value is reported once (and memory stays bounded). */
  private static final AtomicReference<@Nullable String> REPORTED = new AtomicReference<>();

  /** Where the ceiling comes from. */
  public enum Source {

    /** The property is not set: {@link #OPERATE}. */
    DEFAULT,

    /** The property has a valid value. */
    CONFIGURED,

    /** The property has an invalid value: {@link #OFF}. */
    INVALID;

    /**
     * @return the name of the source in the output of the generators.
     */
    public String value() {
      return name().toLowerCase(Locale.ROOT);
    }

  }

  /**
   * The ceiling in effect, with where it comes from.
   */
  public static final class Setting {

    private final AccessCeiling ceiling;

    private final Source source;

    Setting(AccessCeiling ceiling, Source source) {
      this.ceiling = ceiling;
      this.source = source;
    }

    /**
     * @return the ceiling.
     */
    public AccessCeiling ceiling() {
      return this.ceiling;
    }

    /**
     * @return where the ceiling comes from.
     */
    public Source source() {
      return this.source;
    }

  }

  /**
   * @return the name of the ceiling, as in the property and the output of the generators.
   */
  public String value() {
    return name().toLowerCase(Locale.ROOT);
  }

  /**
   * @param permission A permission granted by the host.
   * @return whether this ceiling keeps that permission.
   */
  public boolean permits(AdminPermission permission) {
    return this == OPERATE || (this == VIEW && permission == AdminPermission.VIEW);
  }

  /**
   * @param access The access granted by the host.
   * @return the access with only the permissions this ceiling keeps, the same when it keeps them all.
   */
  public AdminAccess cap(AdminAccess access) {
    Set<AdminPermission> kept = EnumSet.noneOf(AdminPermission.class);
    for (AdminPermission permission : access.permissions()) {
      if (permits(permission)) kept.add(permission);
    }
    if (kept.equals(access.permissions())) return access;
    return AdminAccess.of(access.name(), kept.toArray(new AdminPermission[0]));
  }

  /**
   * @param value The value of the property, {@code null} when it is not set.
   * @return the ceiling of that value.
   */
  static Setting parse(@Nullable String value) {
    if (value == null) return new Setting(OPERATE, Source.DEFAULT);
    switch (value.trim().toLowerCase(Locale.ROOT)) {
      case "off": return new Setting(OFF, Source.CONFIGURED);
      case "view": return new Setting(VIEW, Source.CONFIGURED);
      case "operate": return new Setting(OPERATE, Source.CONFIGURED);
      default: return new Setting(OFF, Source.INVALID);
    }
  }

  /**
   * Reads the ceiling from the global settings, on every call so that a reload applies at once.
   *
   * @return the ceiling in effect, or {@code null} when Berlioz is not set up, so the property
   *   cannot be read yet.
   */
  public static @Nullable Setting current() {
    String value;
    try {
      value = GlobalSettings.get(PROPERTY);
    } catch (IllegalStateException ex) {
      // Berlioz is not set up
      return null;
    }
    Setting setting = parse(value);
    if (setting.source == Source.INVALID) report(value);
    return setting;
  }

  /**
   * Reports an invalid value once, unless another invalid value was reported since.
   */
  private static void report(@Nullable String value) {
    String text = printable(value != null ? value : "");
    String previous = REPORTED.getAndSet(text);
    if (!text.equals(previous)) {
      LOGGER.warn("The property {} of Berlioz administration has the invalid value \"{}\": use off, view or operate. "
          + "Access is off until it is corrected", PROPERTY, text);
    }
  }

  private static String printable(String text) {
    StringBuilder out = new StringBuilder(Math.min(text.length(), MAX_REPORTED));
    for (int i = 0; i < text.length() && i < MAX_REPORTED; i++) {
      char c = text.charAt(i);
      out.append(Character.isISOControl(c) ? '?' : c);
    }
    if (text.length() > MAX_REPORTED) out.append('…');
    return out.toString();
  }

}
