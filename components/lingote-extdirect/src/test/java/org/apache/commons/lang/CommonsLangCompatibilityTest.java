package org.apache.commons.lang;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CommonsLangCompatibilityTest
{
  @Test
  public void escapeHtmlKeepsNullAndEscapesHtmlCharacters() {
    assertEquals("&lt;tag attr=&quot;x&quot;&gt;&amp;&#39;", StringEscapeUtils.escapeHtml("<tag attr=\"x\">&'"));
    assertEquals(null, StringEscapeUtils.escapeHtml(null));
  }

  @Test
  public void equalsHandlesNullValues() {
    assertTrue(StringUtils.equals(null, null));
    assertTrue(StringUtils.equals("value", "value"));
    assertFalse(StringUtils.equals(null, "value"));
    assertFalse(StringUtils.equals("left", "right"));
  }
}
