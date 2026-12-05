package online.olilo.pubpab

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TermsTest {
    @Test
    fun asksUntilThisVersionIsAccepted() {
        assertFalse(Terms.accepted(null))
        assertFalse(Terms.accepted(""))
        // ข้อกำหนดเปลี่ยนเวอร์ชัน → ต้องกดยอมรับใหม่
        assertFalse(Terms.accepted("2020-01-01"))
        assertTrue(Terms.accepted(Terms.VERSION))
    }
}
