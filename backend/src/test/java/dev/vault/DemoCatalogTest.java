package dev.vault;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class DemoCatalogTest {
    @Test void exposesOnlySyntheticMetadata() {
        var catalog = new DemoCatalog().catalog();
        assertEquals("synthetic-only", catalog.mode());
        assertEquals(3, catalog.documents().size());
        assertTrue(catalog.documents().stream().allMatch(d -> d.id().startsWith("demo-")));
        assertEquals(2, catalog.requiredTitles().stream().filter(t -> catalog.documents().stream().anyMatch(d -> d.title().equals(t))).count());
    }
}
