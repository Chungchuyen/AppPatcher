package ymg.pwcca.facebookgoodies;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Unit test JVM thuan cho cong phien ban Messenger (Dot C). */
public class MessengerBuildTest {

    @Test
    public void identifyExactBuild() {
        assertEquals(MessengerBuild.MESSENGER_589,
                MessengerBuild.identify("589.0.0.118.98", 347826165L));
        assertEquals(MessengerBuild.MESSENGER_590,
                MessengerBuild.identify("590.0.0.61.199", 348023593L));
        assertEquals(MessengerBuild.MESSENGER_591,
                MessengerBuild.identify("591.1.0.72.94", 348119570L));
        // Bien the Play lech toi da 9 van nhan; lech 10 fail-closed.
        assertEquals(MessengerBuild.MESSENGER_591,
                MessengerBuild.identify("591.1.0.72.94", 348119575L));
        assertEquals(MessengerBuild.UNSUPPORTED,
                MessengerBuild.identify("591.1.0.72.94", 348119580L));
        assertEquals(MessengerBuild.MESSENGER_584_1,
                MessengerBuild.identify("584.1.0.61.98", 346817021L));
    }

    @Test
    public void identifyPlayVariantWithinDelta9() {
        // Ban Play lech 5 don vi so voi ban goc kiem chung van la cung ban dung.
        assertEquals(MessengerBuild.MESSENGER_589,
                MessengerBuild.identify("589.0.0.118.98", 347826170L));
    }

    @Test
    public void identifyDelta10IsUnsupportedFailClosed() {
        assertEquals(MessengerBuild.UNSUPPORTED,
                MessengerBuild.identify("589.0.0.118.98", 347826175L));
        assertEquals(MessengerBuild.UNSUPPORTED,
                MessengerBuild.identify("999.0.0.0.0", 347826165L));
        assertEquals(MessengerBuild.UNSUPPORTED,
                MessengerBuild.identify(null, 347826165L));
    }

    @Test
    public void identify586RebuildIsDistinctButSharesIs586() {
        assertEquals(MessengerBuild.MESSENGER_586_REBUILD,
                MessengerBuild.identify("586.0.0.55.92", 347215343L));
        assertEquals(MessengerBuild.MESSENGER_586,
                MessengerBuild.identify("586.0.0.55.92", 347215273L));
        assertTrue(MessengerBuild.MESSENGER_586.is586());
        assertTrue(MessengerBuild.MESSENGER_586_REBUILD.is586());
        assertFalse(MessengerBuild.MESSENGER_585.is586());
    }

    @Test
    public void is588IncludesGroupedRowsBuilds() {
        assertTrue(MessengerBuild.MESSENGER_588.is588());
        assertTrue(MessengerBuild.MESSENGER_588_1.is588());
        // 589/590/591 dung grouped rows nen cung chia entry point cua 588.
        assertTrue(MessengerBuild.MESSENGER_589.is588());
        assertTrue(MessengerBuild.MESSENGER_590.is588());
        assertTrue(MessengerBuild.MESSENGER_591.is588());
        assertFalse(MessengerBuild.MESSENGER_585.is588());
        assertFalse(MessengerBuild.UNSUPPORTED.is588());
    }

    @Test
    public void usesGroupedRowsOnlyFor589To591() {
        assertTrue(MessengerBuild.MESSENGER_589.usesGroupedRows());
        assertTrue(MessengerBuild.MESSENGER_590.usesGroupedRows());
        assertTrue(MessengerBuild.MESSENGER_591.usesGroupedRows());
        assertFalse(MessengerBuild.MESSENGER_588_1.usesGroupedRows());
        assertFalse(MessengerBuild.UNSUPPORTED.usesGroupedRows());
    }
}
