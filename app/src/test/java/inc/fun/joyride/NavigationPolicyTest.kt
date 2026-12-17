package inc.`fun`.joyride.skydive

import android.view.accessibility.AccessibilityWindowInfo.*
import org.junit.Assert.*
import org.junit.Test

class NavigationPolicyTest {
    @Test fun ordinaryAppsAreAppWindowsOnly() {
        assertTrue(navigationAllowed(TYPE_APPLICATION, "example.app", null))
        assertFalse(navigationAllowed(TYPE_SYSTEM, "example.app", null))
        assertFalse(navigationAllowed(TYPE_INPUT_METHOD, "example.app", null))
    }

    @Test fun protectedAppsRemainExcluded() {
        for (pkg in protectedApps) {
            assertFalse(navigationAllowed(TYPE_APPLICATION, pkg, null))
            assertFalse(navigationAllowed(TYPE_SYSTEM, pkg, null))
        }
        assertFalse(navigationAllowed(TYPE_APPLICATION, "com.android.settings", null))
    }

    @Test fun systemUiNeedsEvidenceOfTheShade() {
        for (type in listOf(TYPE_APPLICATION, TYPE_SYSTEM)) {
            assertFalse(navigationAllowed(type, "com.android.systemui", null))
        }
        assertFalse(navigationAllowed(TYPE_SYSTEM, "example.app", null))
    }

    @Test fun permissionAndInstallPromptsRemainExcluded() {
        for (prefix in listOf("com.android", "com.google.android")) {
            assertFalse(navigationAllowed(TYPE_APPLICATION, "$prefix.permissioncontroller", null))
            assertFalse(navigationAllowed(TYPE_APPLICATION, "$prefix.packageinstaller", null))
        }
    }
}
