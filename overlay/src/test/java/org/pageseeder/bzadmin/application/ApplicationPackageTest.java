package org.pageseeder.bzadmin.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The host's package root ({@code berlioz.admin.app-package}), labelled {@code [app]}.
 */
final class ApplicationPackageTest {

  @Test
  void readsAPackageName() {
    assertEquals("com.example.shop", GetApplicationPackage.root("com.example.shop"));
    assertEquals("com.example", GetApplicationPackage.root("  com.example \n"));
    assertEquals("myapp", GetApplicationPackage.root("myapp"));
    assertEquals("au.com.example_1.$gen", GetApplicationPackage.root("au.com.example_1.$gen"));
    assertNull(GetApplicationPackage.root(null));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " ", "com.example.", ".com.example", "com..example", "com.example.*",
      "com/example", "com.example, org.example", "1com.example", "com example"})
  void treatsAnythingElseAsNotSet(String value) {
    assertNull(GetApplicationPackage.root(value), value);
  }

}
