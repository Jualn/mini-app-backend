package cn.jualn.miniapp.module.points.model;

/** A verified display name is required for both the service roster and a points report row. */
public record PointsPersonLabel(String personId, String displayName) {
    public PointsPersonLabel {
        if (displayName == null) throw ServiceHoursProblems.missing();
    }
}
