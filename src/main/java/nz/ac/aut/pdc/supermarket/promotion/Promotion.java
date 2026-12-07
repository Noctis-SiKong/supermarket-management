package nz.ac.aut.pdc.supermarket.promotion;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.*;
import java.time.*;
import java.util.*;
import nz.ac.aut.pdc.shared.IdClock;

public record Promotion(String promotionId, Kind kind, BigDecimal payPercent, BigDecimal threshold,
                        BigDecimal reduction, Integer priority, String startsOn, String endsOn, Set<String> barcodes,
                        @JsonInclude(JsonInclude.Include.NON_NULL) DynamicScope dynamicScope) {
    public enum Kind { PERCENT, REDUCTION }
    public enum ScopeKind { PRODUCTS, CATEGORY, STORE }
    public record DynamicScope(ScopeKind kind, String categoryId) {
        public DynamicScope {
            if (kind != ScopeKind.CATEGORY && kind != ScopeKind.STORE)
                throw new IllegalArgumentException("Choose a category or the whole store / 请选择商品大类或全店");
            if (kind == ScopeKind.CATEGORY ? categoryId == null || categoryId.isBlank() : categoryId != null)
                throw new IllegalArgumentException("Check the selected category / 请核对所选大类");
        }
    }
    public Promotion(String id, Kind kind, BigDecimal percent, BigDecimal threshold, BigDecimal reduction,
                     Integer priority, String start, String end, Set<String> barcodes) {
        this(id,kind,percent,threshold,reduction,priority,start,end,barcodes,null);
    }
    public ScopeKind scopeKind() { return dynamicScope == null ? ScopeKind.PRODUCTS : dynamicScope.kind(); }
    /** Pricing consumes the eligible lines resolved on this sale's business connection. */
    public Promotion matchedProducts(Set<String> codes) {
        return new Promotion(promotionId,kind,payPercent,threshold,reduction,priority,startsOn,endsOn,codes);
    }
    public Promotion {
        if (promotionId == null || promotionId.isBlank() || kind == null) throw new IllegalArgumentException("Activity ID/kind required");
        if (LocalDate.parse(startsOn).isAfter(LocalDate.parse(endsOn))) throw new IllegalArgumentException("Invalid activity dates");
        barcodes = Set.copyOf(barcodes);
        if (dynamicScope == null && barcodes.isEmpty()) throw new IllegalArgumentException("Select at least one product / 请至少选择一种商品");
        if (dynamicScope != null && !barcodes.isEmpty()) throw new IllegalArgumentException("Dynamic scope does not take a barcode list / 动态范围不能另存条码清单");
        if (kind == Kind.PERCENT) {
            if (payPercent == null || payPercent.compareTo(BigDecimal.ONE) < 0 || payPercent.compareTo(new BigDecimal("99")) > 0)
                throw new IllegalArgumentException("Pay percentage must be 1–99");
            payPercent = payPercent.stripTrailingZeros();
            if (threshold != null || reduction != null) throw new IllegalArgumentException("Unexpected reduction fields");
        } else {
            if (threshold == null || reduction == null || threshold.signum() <= 0 || reduction.signum() <= 0 || reduction.compareTo(threshold) > 0)
                throw new IllegalArgumentException("Invalid threshold/reduction");
            threshold = threshold.setScale(2, RoundingMode.UNNECESSARY); reduction = reduction.setScale(2, RoundingMode.UNNECESSARY);
            if (payPercent != null) throw new IllegalArgumentException("Unexpected pay percentage");
        }
    }
    public boolean active(Instant now) {
        Instant start = LocalDate.parse(startsOn).atStartOfDay(IdClock.BUSINESS_ZONE).toInstant();
        Instant followingMidnight = LocalDate.parse(endsOn).plusDays(1).atStartOfDay(IdClock.BUSINESS_ZONE).toInstant();
        return !now.isBefore(start) && now.isBefore(followingMidnight);
    }
}
