/*
 * Compatibility subset for the embedded directjngine 2.2.10-01 library.
 * It only calls StringUtils.equals(String, String).
 */
package org.apache.commons.lang;

import java.util.Objects;

public final class StringUtils
{
  private StringUtils() {
    // utility class
  }

  public static boolean equals(final String left, final String right) {
    return Objects.equals(left, right);
  }
}
