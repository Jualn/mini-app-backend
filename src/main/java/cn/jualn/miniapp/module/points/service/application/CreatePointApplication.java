package cn.jualn.miniapp.module.points.service.application;

import java.util.List;

public record CreatePointApplication(String title,String description,List<String> fileIds,String acceptingOrganizationId) {
    public CreatePointApplication { fileIds=List.copyOf(fileIds); }
    public CreatePointApplication(String title,String description,List<String> fileIds) {this(title,description,fileIds,null);}
}
