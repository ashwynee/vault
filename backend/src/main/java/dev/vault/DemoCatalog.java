package dev.vault;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DemoCatalog {
    public record Document(String id, String title, String category, String expiresOn) {}
    public record Catalog(String mode, List<Document> documents, List<String> requiredTitles) {}
    @GetMapping("/api/demo")
    public Catalog catalog() {
        return new Catalog("synthetic-only", List.of(
            new Document("demo-01", "Sample semester transcript", "Education", null),
            new Document("demo-02", "Sample internship certificate", "Employment", null),
            new Document("demo-03", "Sample library membership", "Membership", "2027-03-31")
        ), List.of("Sample semester transcript", "Sample internship certificate", "Sample degree certificate"));
    }
}
