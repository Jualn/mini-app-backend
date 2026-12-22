package cn.jualn.miniapp.module.points.service.plan;

import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.EligibilityKey;
import cn.jualn.miniapp.module.points.mapper.ServiceHoursMapper.EligibilityRow;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static cn.jualn.miniapp.module.points.model.PointsCalendar.start;

/** One scoring or credit evaluation only. Do not share evidence between preview and apply. */
public final class PointsEligibilityFacts {
    private final ServiceHoursMapper store;
    private final Map<EligibilityKey, EligibilityRow> evidence = new HashMap<>();

    public PointsEligibilityFacts(ServiceHoursMapper store) {
        this.store = store;
    }

    public static EligibilityKey key(String person, String organization, LocalDate from, LocalDate through, String session) {
        return new EligibilityKey(person, organization, from, start(from.plusDays(1)), start(through), session);
    }

    public void load(Collection<EligibilityKey> keys) {
        var missing = keys.stream().distinct().filter(key -> !evidence.containsKey(key)).toList();
        for (int i = 0; i < missing.size(); i += 100) {
            var batch = missing.subList(i, Math.min(i + 100, missing.size()));
            for (var row : store.eligibility(batch)) {
                if (evidence.putIfAbsent(batch.get(row.position()), row) != null)
                    throw new IllegalStateException("Overlapping eligibility profiles");
            }
            if (!evidence.keySet().containsAll(batch)) throw new IllegalStateException("Missing eligibility evidence");
        }
    }

    public boolean loaded(EligibilityKey key) {
        return evidence.containsKey(key);
    }

    public EligibilityRow get(EligibilityKey key) {
        if (!evidence.containsKey(key)) load(List.of(key));
        return evidence.get(key);
    }
}
