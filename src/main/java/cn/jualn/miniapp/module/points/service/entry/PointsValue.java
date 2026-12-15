package cn.jualn.miniapp.module.points.service.entry;

import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;

record PointsValue(BigInteger numerator, BigInteger denominator) implements Comparable<PointsValue> {
    static final PointsValue ZERO = fraction(0, 1);

    PointsValue {
        var divisor = numerator.gcd(denominator);
        numerator = numerator.divide(divisor);
        denominator = denominator.divide(divisor);
    }

    static PointsValue fraction(long numerator, long denominator) {
        return new PointsValue(BigInteger.valueOf(numerator), BigInteger.valueOf(denominator));
    }

    static PointsValue decimal(String text) {
        var decimal = new BigDecimal(text);
        return new PointsValue(decimal.unscaledValue(), BigInteger.TEN.pow(decimal.scale()));
    }

    static PointsValue service(JsonNode rule, Integer minutes) {
        if ("FIXED_PER_COMPLETION".equals(rule.path("kind").asText())) return decimal(rule.path("points").asText());
        if ("AGGREGATE_MINUTES".equals(rule.path("kind").asText()))
            return fraction(minutes, rule.path("minutesPerPoint").asInt());
        if (minutes == null || minutes <= rule.path("thresholdMinutes").asInt())
            return decimal(rule.path("basePoints").asText());
        var adjusted = fraction(minutes, rule.path("minutesPerPoint").asInt());
        var cap = decimal(rule.path("maxPoints").asText());
        return adjusted.compareTo(cap) > 0 ? cap : adjusted;
    }

    PointsValue add(PointsValue other) {
        if (denominator.equals(other.denominator))
            return new PointsValue(numerator.add(other.numerator), denominator);
        return new PointsValue(numerator.multiply(other.denominator).add(other.numerator.multiply(denominator)),
                denominator.multiply(other.denominator));
    }

    @Override
    public int compareTo(PointsValue other) {
        return numerator.multiply(other.denominator).compareTo(other.numerator.multiply(denominator));
    }

    String wire() {
        return new BigDecimal(numerator).divide(new BigDecimal(denominator), 2, RoundingMode.HALF_UP).toPlainString();
    }
}
