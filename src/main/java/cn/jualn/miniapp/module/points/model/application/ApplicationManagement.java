package cn.jualn.miniapp.module.points.model.application;

import java.util.List;

public record ApplicationManagement(List<String> operations,String reviewUnavailableReason,String approvalUnavailableReason) {
    public ApplicationManagement(List<String> operations,String reviewUnavailableReason) {this(operations,reviewUnavailableReason,null);}
    public ApplicationManagement { operations=List.copyOf(operations); }
}
