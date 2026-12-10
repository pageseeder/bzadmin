package org.pageseeder.bzadmin.berlioz;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * Typed reads of the fields of a Berlioz diagnostic snapshot, as returned by
 * {@code ConfigurationSnapshot.entries()} and {@code fields()}, such as
 * {@code RedirectFilter.diagnosticSnapshot()}.
 *
 * <p>Berlioz documents the values as a {@code String}, {@code Boolean}, {@code Long},
 * {@code List<String>}, nested map or list of maps, and omits a field without a value. These
 * methods read a field of another type as absent, so that the overlay does not fail on a
 * snapshot from a later Berlioz.
 *
 * @author Christophe Lauret
 * @version 0.14.1
 */
public final class SnapshotFields {

  private SnapshotFields() {
  }

  /**
   * Reads a field whose value is a nested object.
   *
   * <p>The returned map is the one held by the snapshot, not a copy.
   *
   * @param object The fields of a snapshot entry.
   * @param name   The name of a field.
   * @return the value of the field if it is an object, or {@code null} if the field is absent
   *         or of another type.
   */
  @SuppressWarnings("unchecked")
  public static @Nullable Map<String, Object> object(Map<String, Object> object, String name) {
    Object value = object.get(name);
    return value instanceof Map ? (Map<String, Object>) value : null;
  }

  /**
   * Reads a field whose value is a list of objects.
   *
   * <p>Items of the list that are not objects are skipped. The returned list is a new list,
   * but its maps are those held by the snapshot.
   *
   * @param object The fields of a snapshot entry.
   * @param name   The name of a list of objects.
   * @return the objects of the list, in order; empty if the field is absent or not a list.
   */
  @SuppressWarnings("unchecked")
  public static List<Map<String, Object>> objects(Map<String, Object> object, String name) {
    Object value = object.get(name);
    if (!(value instanceof List)) return List.of();
    List<Map<String, Object>> objects = new ArrayList<>();
    for (Object item : (List<Object>) value) {
      if (item instanceof Map) objects.add((Map<String, Object>) item);
    }
    return objects;
  }

  /**
   * Reads a field whose value is text.
   *
   * @param object The fields of a snapshot entry.
   * @param name   The name of a field.
   * @return the value of the field if it is text, or {@code null} if the field is absent or
   *         of another type.
   */
  public static @Nullable String text(Map<String, Object> object, String name) {
    Object value = object.get(name);
    return value instanceof String ? (String) value : null;
  }

  /**
   * Reads a field whose value is a number.
   *
   * <p>Any {@link Number} is accepted and converted with {@link Number#longValue()}, so a
   * decimal value is truncated.
   *
   * @param object    The fields of a snapshot entry.
   * @param name      The name of a field.
   * @param otherwise The value to return if the field is absent or not a number.
   * @return the value of the field as a {@code long} if it is a number, or {@code otherwise}.
   */
  public static long number(Map<String, Object> object, String name, long otherwise) {
    Object value = object.get(name);
    return value instanceof Number ? ((Number) value).longValue() : otherwise;
  }

  /**
   * Reads a field whose value is a boolean flag.
   *
   * @param object The fields of a snapshot entry.
   * @param name   The name of a field.
   * @return {@code true} only if the value of the field is {@link Boolean#TRUE}; {@code false}
   *         if it is {@code false}, absent or of another type.
   */
  public static boolean flag(Map<String, Object> object, String name) {
    return Boolean.TRUE.equals(object.get(name));
  }

}
