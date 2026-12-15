package io.github.venompool888.fluidcapsule.integration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class NotificationStageClassifierTest {
    @Test fun localSendProgressIsRecognized() {
        val result = NotificationStageClassifier.classify(
            NotificationStageClassifier.LOCALSEND_PACKAGE,
            "Receiving holiday.zip 47%",
        )!!
        assertEquals("Sync 47%", result.label)
        assertEquals(47, result.progress)
        assertFalse(result.terminal)

        val ruResult = NotificationStageClassifier.classify(
            NotificationStageClassifier.LOCALSEND_PACKAGE,
            "Получение archive.zip 62%",
            locale = Locale.forLanguageTag("ru"),
        )!!
        assertEquals("Обмен 62%", ruResult.label)
        assertEquals(62, ruResult.progress)
        assertFalse(ruResult.terminal)

        val ruDone = NotificationStageClassifier.classify(
            NotificationStageClassifier.LOCALSEND_PACKAGE,
            "Передача завершена",
            locale = Locale.forLanguageTag("ru"),
        )!!
        assertEquals("Готово", ruDone.label)
        assertEquals(100, ruDone.progress)
        assertTrue(ruDone.terminal)
    }

    @Test fun meituanOrderAndMarketingAreSeparated() {
        val order = NotificationStageClassifier.classify(
            NotificationStageClassifier.MEITUAN_PACKAGE,
            "您的订单骑手已取餐，正在配送中",
        )!!
        assertEquals("On way", order.label)
        assertFalse(order.suppress)

        val zhOrder = NotificationStageClassifier.classify(
            NotificationStageClassifier.MEITUAN_PACKAGE,
            "您的订单骑手已取餐，正在配送中",
            locale = Locale.SIMPLIFIED_CHINESE,
        )!!
        assertEquals("配送中", zhOrder.label)

        val ruOrder = NotificationStageClassifier.classify(
            NotificationStageClassifier.MEITUAN_PACKAGE,
            "您的订单骑手已取餐，正在配送中",
            locale = Locale.forLanguageTag("ru"),
        )!!
        assertEquals("В пути", ruOrder.label)

        val marketing = NotificationStageClassifier.classify(
            NotificationStageClassifier.MEITUAN_PACKAGE,
            "限时红包，点击领券",
        )!!
        assertTrue(marketing.suppress)
    }

    @Test fun localSendFilenamesDoNotTriggerFalseFailedOrDoneStages() {
        val errorLog = NotificationStageClassifier.classify(
            NotificationStageClassifier.LOCALSEND_PACKAGE,
            "Sending error_log.txt 45%",
        )!!
        assertEquals("Sync 45%", errorLog.label)
        assertEquals(45, errorLog.progress)
        assertFalse(errorLog.terminal)

        val completeGuide = NotificationStageClassifier.classify(
            NotificationStageClassifier.LOCALSEND_PACKAGE,
            "Receiving complete_guide.pdf 60%",
        )!!
        assertEquals("Sync 60%", completeGuide.label)
        assertEquals(60, completeGuide.progress)
        assertFalse(completeGuide.terminal)

        val receivedDocs = NotificationStageClassifier.classify(
            NotificationStageClassifier.LOCALSEND_PACKAGE,
            "Receiving received_docs.zip",
        )!!
        assertEquals("Sending", receivedDocs.label)
        assertTrue(receivedDocs.indeterminate)
        assertFalse(receivedDocs.terminal)

        val zhFailedFile = NotificationStageClassifier.classify(
            NotificationStageClassifier.LOCALSEND_PACKAGE,
            "正在发送 失败记录.txt 30%",
            locale = Locale.SIMPLIFIED_CHINESE,
        )!!
        assertEquals("传输中 30%", zhFailedFile.label)
        assertFalse(zhFailedFile.terminal)

        // Real failures and completions still classify as terminal.
        val realFail = NotificationStageClassifier.classify(
            NotificationStageClassifier.LOCALSEND_PACKAGE,
            "Transfer failed: error_log.txt",
        )!!
        assertEquals("Failed", realFail.label)
        assertTrue(realFail.terminal)

        val realDone = NotificationStageClassifier.classify(
            NotificationStageClassifier.LOCALSEND_PACKAGE,
            "Received holiday.zip",
        )!!
        assertEquals("Done", realDone.label)
        assertEquals(100, realDone.progress)
        assertTrue(realDone.terminal)
    }

    @Test fun meituanTransactionalMemberSetMealsAreNotOverSuppressed() {
        listOf(
            "您的外卖订单（会员套餐）已下单，预计25分钟送达",
            "您购买的会员套餐已核销，祝您用餐愉快",
            "会员套餐退款已原路退回",
            "您的餐品：尊享会员套餐请准备取餐",
        ).forEach { transactional ->
            val result = NotificationStageClassifier.classify(
                NotificationStageClassifier.MEITUAN_PACKAGE,
                transactional,
            )
            assertFalse("Should not suppress transactional notice: $transactional", result?.suppress == true)
        }

        val memberPromo = NotificationStageClassifier.classify(
            NotificationStageClassifier.MEITUAN_PACKAGE,
            "开通会员享天天领红包福利",
        )!!
        assertTrue(memberPromo.suppress)
    }
}
