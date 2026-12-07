package nz.ac.aut.pdc.p2;

import java.sql.Connection;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Translations of the four original shop examples. Operator-entered notes are shown verbatim. */
final class ShopAfterSaleNotes {
    record Phrase(String en, String zh) {
        String stored() { return en + " / " + zh; }
        String display(String original, boolean chinese) {
            if (!stored().equals(original)) return original;
            return chinese ? zh : en;
        }
    }
    static final Phrase RETURN_REASON = new Phrase("Unused cup in original packaging", "未使用，包装完整");
    static final Phrase DISPOSITION = new Phrase("Returns inspection bin", "退货待检箱");
    static final Phrase REVIEW = new Phrase("Packaging checked", "包装已核对");

    private final List<String> applications;

    private ShopAfterSaleNotes(List<String> applications) { this.applications = applications; }

    static ShopAfterSaleNotes forStore(Store store) {
        return store.transaction(Connection.TRANSACTION_READ_COMMITTED, c -> {
            var seed = Sql.one(c, "SELECT s.seed_date FROM seed_state s JOIN store_profile p "
                    + "ON s.singleton_id=p.singleton_id WHERE p.singleton_id=1 AND p.purpose='SHOP'");
            if (seed.isEmpty()) return new ShopAfterSaleNotes(List.of());
            String day = ((java.sql.Date) seed.get("SEED_DATE")).toLocalDate().format(DateTimeFormatter.BASIC_ISO_DATE);
            return new ShopAfterSaleNotes(List.of(applicationId(day, 1), applicationId(day, 2),
                    applicationId(day, 3), applicationId(day, 4)));
        });
    }

    static String applicationId(String day, int sample) { return "AS-" + day + "-" + (6300 + sample); }
    static String returnLineId(int sample) { return "RET-SHOP-" + sample; }
    boolean isShop() { return !applications.isEmpty(); }

    String review(String document, long version, String original, boolean chinese) {
        // The first case was left pending for the user. Cases 2–4 were approved at submission v2.
        return version == 2 && document != null && applications.indexOf(document) >= 1
                ? REVIEW.display(original, chinese) : original;
    }

    String reason(String document, String line, String original, boolean chinese) {
        return seededLine(document, line) ? RETURN_REASON.display(original, chinese) : original;
    }

    String disposition(String document, String line, String original, boolean chinese) {
        return seededLine(document, line) ? DISPOSITION.display(original, chinese) : original;
    }

    private boolean seededLine(String document, String line) {
        int index = document == null ? -1 : applications.indexOf(document);
        return index >= 0 && returnLineId(index + 1).equals(line);
    }
}
