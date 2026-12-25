package ymg.pwcca.facebookgoodies;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

/** Unit test JVM thuan cho FilterPolicy.partition (Dot C). */
public class FilterPolicyTest {

    @Test
    public void partitionRemovesAdsAndKeepsOrder() {
        List<String> source = Arrays.asList("post1", "ad1", "post2", "ad2", "post3");
        List<String> kept = FilterPolicy.partition(source, s -> s.startsWith("ad"));
        assertEquals(Arrays.asList("post1", "post2", "post3"), kept);
    }

    @Test
    public void partitionReturnsSameInstanceWhenNothingRemoved() {
        List<String> source = Arrays.asList("post1", "post2");
        assertSame(source, FilterPolicy.partition(source, s -> false));
    }

    @Test
    public void partitionKeepsEverythingWhenAllAreAds() {
        List<String> source = Arrays.asList("ad1", "ad2");
        assertTrue(FilterPolicy.partition(source, s -> true).isEmpty());
    }

    @Test
    public void partitionKeepsNullItemsAndClassifierFailures() {
        List<String> source = Arrays.asList("post1", null, "post2");
        List<String> kept = FilterPolicy.partition(source, s -> {
            if ("post2".equals(s)) throw new RuntimeException("boom");
            return false;
        });
        assertEquals(source, kept);
    }

    @Test
    public void partitionEmptyListReturnsSameInstance() {
        List<String> source = Collections.emptyList();
        assertSame(source, FilterPolicy.partition(source, s -> true));
    }
}
