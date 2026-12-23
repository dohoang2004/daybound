package vn.ngayden.countdown

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeMigrationTest {
    @Test fun savedNamesKeepOnlyCurrentChoices() {
        for(name in listOf(null,"","OLED","GRAY","DAWN","unknown"))
            assertEquals(name,AppTheme.DAWN,AppTheme.fromSaved(name))
        for(name in listOf("GLASS","RAIN")) assertEquals(AppTheme.RAIN,AppTheme.fromSaved(name))
        assertEquals(AppTheme.LIGHT,AppTheme.fromSaved("LIGHT"))
        assertEquals(AppTheme.SYSTEM,AppTheme.fromSaved("SYSTEM"))
    }

    @Test fun onlySystemFollowsNightMode() {
        for(night in listOf(true,false)) {
            assertEquals(AppTheme.DAWN,AppTheme.DAWN.resolve(night))
            assertEquals(AppTheme.DAWN,AppTheme.RAIN.resolve(night))
            assertEquals(AppTheme.LIGHT,AppTheme.LIGHT.resolve(night))
            assertEquals(if(night) AppTheme.DAWN else AppTheme.LIGHT,AppTheme.SYSTEM.resolve(night))
        }
    }
}
