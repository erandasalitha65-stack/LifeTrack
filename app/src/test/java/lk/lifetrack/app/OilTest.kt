package lk.lifetrack.app

import org.junit.Assert.assertEquals
import org.junit.Test

class OilTest {
    private fun x(fat: Double, salt: Double, lv: Int, packet: Boolean = false) = Oil.extraFat(fat, salt, packet, lv)

    @Test fun plainCurryBecomesLikeATemperedOne() {
        assertEquals(0.0, x(2.4, 1.0, Oil.LIST), 0.001)
        assertEquals(4.5, x(2.4, 1.0, Oil.TEMPERED), 0.001)   // 6.9 g: the list's tempered curries have about 7
        assertEquals(8.0, x(2.4, 1.0, Oil.HEAVY), 0.001)
    }

    @Test fun oilIsNotCountedTwice() {
        assertEquals(0.4, x(7.1, 1.0, Oil.TEMPERED), 0.001)
        assertEquals(0.0, x(12.9, 1.0, Oil.HEAVY), 0.001)
    }

    @Test fun otherFoodStaysTheSame() {
        assertEquals(0.0, x(0.5, 0.15, Oil.HEAVY), 0.001)          // rice
        assertEquals(0.0, x(9.0, Double.NaN, Oil.HEAVY), 0.001)    // egg
        assertEquals(0.0, x(2.0, 1.0, Oil.HEAVY, true), 0.001)     // packet
    }

    @Test fun partsOfTheDay() {
        assertEquals(listOf(2, 0, 0, 1, 1, 2, 2), listOf(3, 4, 10, 11, 15, 16, 21).map { Meals.part(it) })
    }
}
