package cn.jualn.miniapp.module.person.model;

import java.time.LocalDateTime;

public record PersonOrganization(String organizationId,String name,String description,String status,String version,LocalDateTime createdAt,LocalDateTime updatedAt,String type) {}
