package cn.jualn.miniapp.module.points.service.entry;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigInteger;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PointsProjectSummary(String project, String projectName, String points, BigInteger count, BigInteger minutes) {}
