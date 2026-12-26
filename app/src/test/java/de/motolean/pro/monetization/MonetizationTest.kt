package de.motolean.pro.monetization

import de.motolean.pro.model.AppTab
import org.junit.Assert.*
import org.junit.Test

class MonetizationTest {
    @Test fun freeAndPendingDoNotUnlockPremium() {
        for (feature in ProFeature.entries) {
            assertFalse(Membership(StoreMode.PLAY_TEST).allows(feature))
            assertFalse(Membership(StoreMode.PLAY_TEST, pending = true).allows(feature))
            assertTrue(Membership(StoreMode.PLAY_TEST, pro = true).allows(feature))
            assertTrue(Membership(StoreMode.OFFLINE_BETA).allows(feature))
        }
    }

    @Test fun bannerNeverInCockpitCalibrationBackgroundOrOpenRide() {
        val eligible = Membership(StoreMode.LOCAL_PREVIEW, adsOptedIn = true, adsReady = true)
        for (tab in AppTab.entries) {
            assertFalse(canShowBanner(eligible, tab, true, true))
            assertFalse(canShowBanner(eligible, tab, false, false))
            assertFalse(canShowStore(tab, true, true))
            val expected = tab == AppTab.STATS || tab == AppTab.SETTINGS
            assertEquals(expected, canShowBanner(eligible, tab, false, true))
            assertEquals(expected, canShowStore(tab, false, true))
        }
    }

    @Test fun bannerFailsClosedAndProNeverShowsAds() {
        val eligible = Membership(StoreMode.PLAY_TEST, adsOptedIn = true, adsReady = true)
        listOf(eligible.copy(adsReady = false), eligible.copy(adsOptedIn = false),
            eligible.copy(pro = true), eligible.copy(pending = true), eligible.copy(busy = true),
            eligible.copy(mode = StoreMode.OFFLINE_BETA)).forEach {
            assertFalse(canShowBanner(it, AppTab.SETTINGS, false, true))
        }
    }
}
