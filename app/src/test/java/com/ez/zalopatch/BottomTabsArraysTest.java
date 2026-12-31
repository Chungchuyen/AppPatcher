package com.ez.zalopatch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class BottomTabsArraysTest {
    @Test
    public void hideBothDiscoveryAndTimelineKeepsArraysPaired() {
        List<String> tabs = List.of("MESSAGE", "PHONEBOOK", "DISCOVERY", "TIMELINE", "ME");
        BottomTabsArrays.Result result = BottomTabsArrays.configure(
                tabs, new int[]{1, 2, 3, 4, 5},
                new boolean[]{true, false, false, false, false},
                true, true, false, null, 0);
        assertEquals(List.of("MESSAGE", "PHONEBOOK", "ME"), result.tabs);
        assertEquals(3, result.icons.length);
        assertEquals(5, result.icons[2]);
        assertEquals(3, result.preloaded.length);
    }

    @Test
    public void fiveToThreeTabsMustNotifyPagerAdapter() {
        List<String> before = List.of("MESSAGE", "PHONEBOOK", "DISCOVERY", "TIMELINE", "ME");
        List<String> after = List.of("MESSAGE", "PHONEBOOK", "ME");
        assertTrue(BottomTabsArrays.shouldNotifyPager(before, after));
        assertFalse(BottomTabsArrays.shouldNotifyPager(after, after));
        // Giữa onMeasure/populate hoặc ngoài main thread: hoãn, không đổi tại chỗ.
        assertTrue(BottomTabsArrays.shouldDeferApply(true, true, true));
        assertTrue(BottomTabsArrays.shouldDeferApply(false, false, true));
        assertFalse(BottomTabsArrays.shouldDeferApply(true, false, true));
        assertFalse(BottomTabsArrays.shouldDeferApply(false, true, false));
    }

    @Test
    public void hiddenTabIndexFallsBackToMessagesNeverNegative() {
        List<String> tabs = List.of("MESSAGE", "PHONEBOOK", "ME");
        assertEquals(0, BottomTabsArrays.safeIndex(tabs, "DISCOVERY", "MESSAGE"));
        assertEquals(0, BottomTabsArrays.safeIndex(tabs, "TIMELINE", "MESSAGE"));
        assertEquals(2, BottomTabsArrays.safeIndex(tabs, "ME", "MESSAGE"));
        assertFalse(BottomTabsArrays.safeIndex(tabs, "DISCOVERY", "MESSAGE") < 0);
    }
}
