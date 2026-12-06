package nz.ac.aut.pdc.supermarket.sales;

import java.math.*;
import java.time.Instant;
import java.util.*;
import nz.ac.aut.pdc.supermarket.promotion.Promotion;

/** One offer per basket. Allocate exact cent remainders using stable line numbers. */
public final class Pricing {
    public record Line(String lineId, String barcode, String productName, BigDecimal unitPrice, int quantity) {
        public Line {
            if (lineId == null || lineId.isBlank() || quantity < 1 || quantity > 9999 || unitPrice == null || unitPrice.signum() < 0)
                throw new IllegalArgumentException("Invalid sale line");
        }
        public long grossCents() {
            return cents(unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(4, RoundingMode.HALF_UP).setScale(2, RoundingMode.HALF_UP));
        }
    }
    public record SaleLineSnapshot(String lineId, String productNameSnapshot, BigDecimal unitPriceSnapshot,
        BigDecimal grossAmount, Promotion promotionSnapshot, boolean promotionApplicable, BigDecimal discountAmount, BigDecimal paidAmount) {}
    public record Quote(Promotion promotion, BigDecimal grossTotal, BigDecimal discountTotal,
                        BigDecimal paidTotal, List<SaleLineSnapshot> lines) {
        public Quote { lines = List.copyOf(lines); }
    }
    private record Candidate(Promotion promotion, BigInteger discount, BigInteger weight) {}

    public Quote quote(List<Line> lines, Collection<Promotion> promotions, Instant now) {
        if (lines.isEmpty() || lines.stream().map(Line::lineId).distinct().count() != lines.size())
            throw new IllegalArgumentException("Sale requires unique stable lines");
        BigInteger gross = lines.stream().map(line -> BigInteger.valueOf(line.grossCents())).reduce(BigInteger.ZERO, BigInteger::add);
        List<Candidate> candidates = new ArrayList<>();
        for (Promotion p : promotions) {
            if (!p.active(now)) continue;
            BigInteger weight = lines.stream().filter(line -> p.barcodes().contains(line.barcode()))
                .map(line -> BigInteger.valueOf(line.grossCents())).reduce(BigInteger.ZERO, BigInteger::add);
            if (weight.signum() == 0) continue;
            BigInteger discount;
            if (p.kind() == Promotion.Kind.REDUCTION) {
                if (weight.compareTo(p.threshold().movePointRight(2).toBigIntegerExact()) < 0) continue;
                discount = p.reduction().movePointRight(2).toBigIntegerExact();
            } else {
                BigInteger payable = new BigDecimal(weight).multiply(p.payPercent()).movePointLeft(2)
                    .setScale(0, RoundingMode.HALF_UP).toBigIntegerExact();
                discount = weight.subtract(payable);
            }
            candidates.add(new Candidate(p, discount, weight));
        }
        candidates.sort(Comparator.comparing(Candidate::discount).reversed()
            .thenComparing(c -> c.promotion().priority(), Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(c -> c.promotion().promotionId()));
        Candidate winner = candidates.isEmpty() ? new Candidate(null, BigInteger.ZERO, BigInteger.ZERO) : candidates.get(0);
        Map<String, BigInteger> allocated = allocate(lines, winner);
        List<SaleLineSnapshot> result = new ArrayList<>();
        for (Line line : lines) {
            BigInteger discount = allocated.getOrDefault(line.lineId(), BigInteger.ZERO);
            BigInteger weight = BigInteger.valueOf(line.grossCents());
            boolean eligible = winner.promotion() != null && winner.promotion().barcodes().contains(line.barcode());
            result.add(new SaleLineSnapshot(line.lineId(), line.productName(), line.unitPrice(), new BigDecimal(weight, 2),
                winner.promotion(), eligible, new BigDecimal(discount, 2), new BigDecimal(weight.subtract(discount), 2)));
        }
        return new Quote(winner.promotion(), new BigDecimal(gross, 2), new BigDecimal(winner.discount(), 2),
            new BigDecimal(gross.subtract(winner.discount()), 2), result);
    }

    private Map<String, BigInteger> allocate(List<Line> lines, Candidate winner) {
        Map<String, BigInteger> amounts = new HashMap<>();
        if (winner.discount().signum() == 0) return amounts;
        Map<String, BigInteger> remainders = new HashMap<>();
        BigInteger residual = winner.discount();
        for (Line line : lines) {
            if (!winner.promotion().barcodes().contains(line.barcode())) continue;
            BigInteger[] qr = winner.discount().multiply(BigInteger.valueOf(line.grossCents())).divideAndRemainder(winner.weight());
            amounts.put(line.lineId(), qr[0]);
            remainders.put(line.lineId(), qr[1]);
            residual = residual.subtract(qr[0]);
        }
        List<String> order = new ArrayList<>(remainders.keySet());
        order.sort(Comparator.<String, BigInteger>comparing(remainders::get).reversed().thenComparing(Comparator.naturalOrder()));
        for (int i = 0; i < residual.intValueExact(); i++) amounts.merge(order.get(i), BigInteger.ONE, BigInteger::add);
        return amounts;
    }
    public static long cents(BigDecimal amount) { return amount.movePointRight(2).longValueExact(); }
    public static BigDecimal money(long cents) { return BigDecimal.valueOf(cents, 2); }
}
