/*
 * Compatibility subset for the embedded directjngine 2.2.10-01 library.
 * Its only Commons Lang call is escapeHtml(String), so use Commons Text instead
 * of shipping the vulnerable and discontinued Commons Lang 2 artifact.
 */
package org.apache.commons.lang;

import static org.apache.commons.text.StringEscapeUtils.escapeHtml4;

public final class StringEscapeUtils
{
  private StringEscapeUtils() {
    // utility class
  }

  public static String escapeHtml(final String input) {
    String escaped = escapeHtml4(input);
    return escaped == null ? null : escaped.replace("'", "&#39;");
  }
}
