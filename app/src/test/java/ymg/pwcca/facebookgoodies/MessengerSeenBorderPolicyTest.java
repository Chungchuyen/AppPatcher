package ymg.pwcca.facebookgoodies;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Unit test JVM thuan cho MessengerSeenBorderPolicy (Dot C). */
public class MessengerSeenBorderPolicyTest {

    @Test
    public void showRequiresEnabledIncomingAndNewerMessage() {
        assertTrue(MessengerSeenBorderPolicy.show(true, true, 200L, 100L));
        assertFalse(MessengerSeenBorderPolicy.show(false, true, 200L, 100L));
        assertFalse(MessengerSeenBorderPolicy.show(true, false, 200L, 100L));
        assertFalse(MessengerSeenBorderPolicy.show(true, true, 100L, 100L));
        assertFalse(MessengerSeenBorderPolicy.show(true, true, 0L, 0L));
    }

    @Test
    public void initialReadKeepsPreviousWhenAlreadySet() {
        assertEquals(50L, MessengerSeenBorderPolicy.initialRead(100L, 0L, 50L));
        assertEquals(0L, MessengerSeenBorderPolicy.initialRead(0L, 0L, 0L));
    }

    @Test
    public void initialReadIgnoresObservedAtOrAfterLocalRead() {
        // Policy goc (FacebookGoodies): local > 0 va observed >= local thi giu previous.
        // Vi du goc: initialRead(300, 300, 0) == 0. Observed truoc local thi lay observed.
        assertEquals(0L, MessengerSeenBorderPolicy.initialRead(150L, 100L, 0L));
        assertEquals(0L, MessengerSeenBorderPolicy.initialRead(100L, 100L, 0L));
        assertEquals(100L, MessengerSeenBorderPolicy.initialRead(100L, 150L, 0L));
        assertEquals(100L, MessengerSeenBorderPolicy.initialRead(100L, 0L, 0L));
    }

    @Test
    public void syncedReadAdvancesOnlyWhenLive() {
        assertEquals(200L, MessengerSeenBorderPolicy.syncedRead(200L, 100L, true, false));
        assertEquals(100L, MessengerSeenBorderPolicy.syncedRead(50L, 100L, true, false));
        assertEquals(100L, MessengerSeenBorderPolicy.syncedRead(200L, 100L, false, true));
        assertEquals(200L, MessengerSeenBorderPolicy.syncedRead(200L, 100L, false, false));
    }

    @Test
    public void sentWatermarkPrefersExplicit() {
        assertEquals(300L, MessengerSeenBorderPolicy.sentWatermark(300L, 200L, 100L));
        assertEquals(200L, MessengerSeenBorderPolicy.sentWatermark(null, 200L, 100L));
        assertEquals(100L, MessengerSeenBorderPolicy.sentWatermark(0L, null, 100L));
        assertEquals(0L, MessengerSeenBorderPolicy.sentWatermark(null, null, null));
    }
}
