package nz.ac.aut.pdc.p2;

import java.sql.Timestamp;
import java.time.LocalDate;

/** Read-only clues for selecting a document. The number remains the sole lookup key. */
record DocumentChoice(String id, DocumentKind kind, LocalDate day, String status, String english, String chinese) {
    static LocalDate businessDate(Object date) {
        return date instanceof Timestamp time ? time.toInstant().atZone(Startup.BUSINESS_ZONE).toLocalDate() : null;
    }

    String caption(Desktop ui) {
        String state = switch (status) {
            case "DRAFT" -> ui.t("Draft", "草稿");
            case "" -> "";
            default -> InventoryPanel.status(ui, status);
        };
        String date = day == null ? ui.t("Business date unconfirmed", "业务日期待确认") : day.toString();
        String type = kind==DocumentKind.RECEIPT ? ui.t("Goods receipt","收货单") : ui.t(kind.english,kind.chinese);
        return type + " · " + date + (state.isEmpty() ? "" : " · " + state);
    }
}
