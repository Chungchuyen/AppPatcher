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
    public void parseProcessesFindsMainAndSubProcessesOnly() {
        String ps = "  PID NAME\n"
                + " 1234 com.zing.zalo\n"
                + " 1235 com.zing.zalo:push\n"
                + " 1236 com.zing.zalo2\n"
                + " 1237 com.facebook.katana\n"
                + "bad line\n";
        assertEquals(
                List.of(new ForceStopPolicy.ProcessInfo(1234, "com.zing.zalo"),
                        new ForceStopPolicy.ProcessInfo(1235, "com.zing.zalo:push")),
                ForceStopPolicy.parseProcesses(ps, "com.zing.zalo"));
        assertTrue(ForceStopPolicy.parseProcesses(ps, "com.android.systemui").isEmpty());
        assertTrue(ForceStopPolicy.parseProcesses(null, "com.zing.zalo").isEmpty());
    }

    @Test
    public void parseProcessesFiltersOtherUsersAndClassifiesMain() {
        String ps = "  PID USER NAME\n"
                + " 1234 u0_a123 com.zing.zalo\n"
                + " 1235 u0_a123 com.zing.zalo:push\n"
                + " 2234 u999_a123 com.zing.zalo\n";
        var processes = ForceStopPolicy.parseProcesses(ps, "com.zing.zalo");
        assertEquals(2, processes.size());
        assertTrue(ForceStopPolicy.isMain(processes.get(0), "com.zing.zalo"));
        assertFalse(ForceStopPolicy.isMain(processes.get(1), "com.zing.zalo"));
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
