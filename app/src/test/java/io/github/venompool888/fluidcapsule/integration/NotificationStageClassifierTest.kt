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
}
