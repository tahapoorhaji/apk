package com.nava.lifeos

import com.nava.lifeos.core.navigation.IranLandmarkGeocoder
import com.nava.lifeos.data.NavigatorApp
import com.nava.lifeos.skills.NavigationSkill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IranLandmarkGeocoderTest {

    @Test
    fun `offline table resolves major Iranian landmarks without network`() {
        val milad = IranLandmarkGeocoder.resolveOffline("برج میلاد")
        assertNotNull(milad)
        assertEquals(35.7448, milad!!.lat, 0.01)
        assertEquals(51.3753, milad.lng, 0.01)

        val azadi = IranLandmarkGeocoder.resolveOffline("میدان آزادی")
        assertNotNull(azadi)
        assertEquals(35.6997, azadi!!.lat, 0.01)

        val mashhad = IranLandmarkGeocoder.resolveOffline("حرم امام رضا")
        assertNotNull(mashhad)
        assertTrue(mashhad!!.lat in 36.2..36.4)

        assertNotNull(IranLandmarkGeocoder.resolveOffline("سی و سه پل"))
        assertNotNull(IranLandmarkGeocoder.resolveOffline("کیش"))
    }

    @Test
    fun `neshan and balad never emit geo 0,0 for resolved or offline landmarks`() {
        val installed = mapOf(
            NavigatorApp.NESHAN to "org.rajman.neshan.traffic.tehran.navigator",
            NavigatorApp.BALAD to "com.baladmaps",
            NavigatorApp.WAZE to "com.waze",
            NavigatorApp.GOOGLE_MAPS to "com.google.android.apps.maps",
        )
        val miladPoint = IranLandmarkGeocoder.resolveOffline("برج میلاد")!!

        val neshanPlan = NavigationSkill.buildNavigationPlan(
            destination = "برج میلاد",
            preferred = NavigatorApp.NESHAN,
            isPoiSearch = false,
            installedByNav = installed,
            resolvedPoint = miladPoint,
        )
        assertFalse(neshanPlan.uriString.contains("geo:0,0"))
        assertTrue(neshanPlan.uriString.startsWith("https://nshn.ir/?lat="))
        assertEquals("org.rajman.neshan.traffic.tehran.navigator", neshanPlan.targetPackage)

        val baladPlan = NavigationSkill.buildNavigationPlan(
            destination = "برج میلاد",
            preferred = NavigatorApp.BALAD,
            isPoiSearch = false,
            installedByNav = installed,
            resolvedPoint = miladPoint,
        )
        assertFalse(baladPlan.uriString.contains("geo:0,0"))
        assertTrue(baladPlan.uriString.startsWith("https://balad.ir/location?latitude="))
        assertEquals("com.baladmaps", baladPlan.targetPackage)

        val wazePlan = NavigationSkill.buildNavigationPlan(
            destination = "برج میلاد",
            preferred = NavigatorApp.WAZE,
            isPoiSearch = false,
            installedByNav = installed,
            resolvedPoint = miladPoint,
        )
        assertTrue(wazePlan.uriString.startsWith("waze://?ll="))

        // Offline unknown obscure address must NOT emit geo:0,0?q=...
        val offlineUnknown = NavigationSkill.buildNavigationPlan(
            destination = "کوچه ناشناخته فلان ۱۲۳",
            preferred = NavigatorApp.NESHAN,
            isPoiSearch = false,
            installedByNav = installed,
            resolvedPoint = null,
        )
        assertTrue(offlineUnknown.needsInternetForExactPin)
        assertFalse(offlineUnknown.uriString.contains("geo:0,0"))
    }
}
