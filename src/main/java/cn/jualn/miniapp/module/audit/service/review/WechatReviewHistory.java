package cn.jualn.miniapp.module.audit.service.review;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;

/** Summary of historic wx_detail only; not the current round's decision policy. */
@RequiredArgsConstructor
final class WechatReviewHistory {
    private final ObjectMapper objectMapper;

    MachineFacts parseMachineFacts(String detail) {
        if (!StringUtils.hasText(detail)) {
            return new MachineFacts(null, null, List.of());
        }
        try {
            JsonNode root = objectMapper.readTree(detail);
            MachineAccumulator accumulator = new MachineAccumulator();
            collectMachineFacts(root, accumulator);
            Integer score = accumulator.maxProbability == null
                    ? null : normalizeScore(accumulator.maxProbability);
            return new MachineFacts(accumulator.suggest, score, List.copyOf(accumulator.labels));
        } catch (Exception ignored) {
            return new MachineFacts(null, null, List.of());
        }
    }

    private void collectMachineFacts(JsonNode node, MachineAccumulator accumulator) {
        if (node == null) return;
        if (node.isObject()) {
            node.fields().forEachRemaining(entry -> {
                String name = entry.getKey();
                JsonNode value = entry.getValue();
                if ("suggest".equals(name) && accumulator.suggest == null && value.isTextual()) {
                    accumulator.suggest = value.asText();
                } else if ("label".equals(name) && (value.isInt() || value.isLong() || value.isTextual())) {
                    accumulator.labels.add("wx-label-" + value.asText());
                } else if ("prob".equals(name) && value.isNumber()) {
                    double probability = value.asDouble();
                    accumulator.maxProbability = accumulator.maxProbability == null
                            ? probability : Math.max(accumulator.maxProbability, probability);
                }
                collectMachineFacts(value, accumulator);
            });
        } else if (node.isArray()) {
            node.forEach(child -> collectMachineFacts(child, accumulator));
        }
    }

    private int normalizeScore(double probability) {
        double value = probability <= 1D ? probability * 100D : probability;
        return (int) Math.round(Math.max(0D, Math.min(100D, value)));
    }

    String machineConclusion(MachineFacts facts) {
        return StringUtils.hasText(facts.suggest())
                ? "wechat-" + facts.suggest() : "wechat-risk";
    }

    record MachineFacts(String suggest, Integer riskScore, List<String> labels) {
    }

    private static class MachineAccumulator {
        private String suggest;
        private Double maxProbability;
        private final Set<String> labels = new LinkedHashSet<>();
    }
}
