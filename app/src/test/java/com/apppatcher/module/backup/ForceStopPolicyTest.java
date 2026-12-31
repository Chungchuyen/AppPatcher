package com.apppatcher.module.backup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class ForceStopPolicyTest {
    @Test
    public void eligibilityNeedsAllConditions() {
        assertTrue(new ForceStopPolicy.Candidate("zalo", "Zalo", "com.zing.zalo",
                true, true, true, true).eligible());
        assertFalse(new ForceStopPolicy.Candidate("zalo", "Zalo", "com.zing.zalo",
                true, true, true, false).eligible());
        assertFalse(new ForceStopPolicy.Candidate("zalo", "Zalo", "com.zing.zalo",
                true, false, true, true).eligible());
        assertFalse(new ForceStopPolicy.Candidate("zalo", "Zalo", "com.zing.zalo",
                true, true, null, true).eligible());
        assertFalse(new ForceStopPolicy.Candidate("x", "X", "com.android.systemui",
                true, true, true, true).eligible());
        assertFalse(new ForceStopPolicy.Candidate("x", "X", "com.apppatcher.module",
                true, true, true, true).eligible());
    }

    @Test
    public void orderFiltersForeignPackagesAndZaloLast() {
        assertEquals(
                List.of("com.facebook.katana", "com.facebook.orca", "com.zing.zalo"),
                ForceStopPolicy.orderSelected(List.of(
                        "com.zing.zalo", "com.android.systemui",
                        "com.facebook.orca", "com.facebook.katana",
                        "com.facebook.katana", "com.apppatcher.module")));
        assertTrue(ForceStopPolicy.orderSelected(null).isEmpty());
        assertTrue(ForceStopPolicy.orderSelected(List.of("com.example.app")).isEmpty());
    }
}
