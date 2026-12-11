package com.example.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UserManualContentTest {

  @Test
  fun `english and bangla manuals expose matching structured sections`() {
    val en = UserManualContent.sectionsFor(ManualLanguage.ENGLISH)
    val bn = UserManualContent.sectionsFor(ManualLanguage.BANGLA)

    assertEquals(4, en.size)
    assertEquals(4, bn.size)
    assertEquals(en.map { it.id }, bn.map { it.id })

    for (section in en + bn) {
      assertTrue(section.title.isNotBlank())
      assertTrue(section.summary.isNotBlank())
      assertTrue(section.bullets.isNotEmpty())
      assertTrue(section.bullets.all { it.title.isNotBlank() && it.detail.isNotBlank() })
    }
  }
}
