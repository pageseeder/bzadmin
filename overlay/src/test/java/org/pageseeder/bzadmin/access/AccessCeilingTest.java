package org.pageseeder.bzadmin.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

final class AccessCeilingTest {

  @Test
  void isOperateByDefault() {
    AccessCeiling.Setting setting = AccessCeiling.parse(null);
    assertEquals(AccessCeiling.OPERATE, setting.ceiling());
    assertEquals(AccessCeiling.Source.DEFAULT, setting.source());
  }

  @Test
  void acceptsTheValuesTrimmedInAnyCase() {
    assertEquals(AccessCeiling.OFF, AccessCeiling.parse("off").ceiling());
    assertEquals(AccessCeiling.VIEW, AccessCeiling.parse(" View ").ceiling());
    assertEquals(AccessCeiling.OPERATE, AccessCeiling.parse("OPERATE").ceiling());
    assertEquals(AccessCeiling.Source.CONFIGURED, AccessCeiling.parse("view").source());
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " ", "true", "false", "readonly", "operator", "view,operate", "on"})
  void failsClosedOnOtherValues(String value) {
    AccessCeiling.Setting setting = AccessCeiling.parse(value);
    assertEquals(AccessCeiling.OFF, setting.ceiling(), value);
    assertEquals(AccessCeiling.Source.INVALID, setting.source(), value);
  }

  @Test
  void neverGrantsAPermission() {
    AdminAccess viewer = AdminAccess.of("viewer", AdminPermission.VIEW);
    AdminAccess none = AdminAccess.of("user");
    for (AccessCeiling ceiling : AccessCeiling.values()) {
      assertFalse(ceiling.cap(viewer).has(AdminPermission.OPERATE), ceiling.name());
      assertTrue(ceiling.cap(none).permissions().isEmpty(), ceiling.name());
    }
  }

  @Test
  void capsTheOperator() {
    AdminAccess operator = AdminAccess.of("operator", AdminPermission.OPERATE);
    assertSame(operator, AccessCeiling.OPERATE.cap(operator));
    AdminAccess viewing = AccessCeiling.VIEW.cap(operator);
    assertEquals(Set.of(AdminPermission.VIEW), viewing.permissions());
    assertEquals("operator", viewing.name(), "Kept for the audit");
    assertTrue(AccessCeiling.OFF.cap(operator).permissions().isEmpty());
  }

  @Test
  void verdictHoldsTheCappedAccess() {
    AdminAccess operator = AdminAccess.of("operator", AdminPermission.OPERATE);
    AdminVerdict verdict = new AdminVerdict(operator, AccessCeiling.VIEW, null);
    assertTrue(verdict.allows(AdminPermission.VIEW));
    assertFalse(verdict.allows(AdminPermission.OPERATE));
    assertTrue(verdict.granted().has(AdminPermission.OPERATE));
    // Not read before Berlioz is set up: left to the guard
    assertTrue(new AdminVerdict(operator, null, null).allows(AdminPermission.OPERATE));
  }

}
