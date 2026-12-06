package nz.ac.aut.pdc.p2;

/** The document types staff see in history, with their exact persisted kind. */
enum DocumentKind {
    SALE("Sale","销售"),
    AFTERSALE("Return or exchange","退换货"),
    RECEIPT("Goods received","收货"),
    TRANSFER("Move to shelf","上架"),
    OPENING("Opening stock","期初库存"),
    LOSS("Goods lost or damaged","报损"),
    LOSS_CORRECTION("Correction","修正登记"),
    REVERSAL("Whole-document reversal","整单冲销");

    final String english, chinese;

    DocumentKind(String english,String chinese) {this.english=english;this.chinese=chinese;}

    static DocumentKind matching(String text) {
        for (var kind:values()) {
            if (kind.name().equalsIgnoreCase(text) || kind.english.equalsIgnoreCase(text) || kind.chinese.equals(text)) return kind;
        }
        return null;
    }
}
