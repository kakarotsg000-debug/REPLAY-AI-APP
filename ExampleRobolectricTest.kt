package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.control.SimpleMathEvaluator
import com.example.data.ConversationMessage
import com.example.data.IntentCategory
import com.example.data.MessageSender
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Replay AI", appName)
    }

    @Test
    fun `math evaluator computes expressions accurately`() {
        assertEquals(14.0, SimpleMathEvaluator.evaluate("2 + 3 * 4"), 0.0001)
        assertEquals(20.0, SimpleMathEvaluator.evaluate("(2 + 3) * 4"), 0.0001)
        assertEquals(8.0, SimpleMathEvaluator.evaluate("2 ^ 3"), 0.0001)
    }

    @Test
    fun `conversation message map omits null optional keys and id`() {
        val msg = ConversationMessage(
            id = "doc_123",
            sender = MessageSender.USER.name,
            text = "Hey Replay",
            intentCategory = IntentCategory.CONVERSATION.name,
            planStepsSummary = null,
            sourcesSummary = null
        )
        val map = msg.toCreateMap("user_abc")
        assertFalse(map.containsKey("id"))
        assertFalse(map.containsKey("planStepsSummary"))
        assertFalse(map.containsKey("sourcesSummary"))
        assertTrue(map.containsKey("createdAt"))
        assertEquals("user_abc", map["userId"])
    }
}
