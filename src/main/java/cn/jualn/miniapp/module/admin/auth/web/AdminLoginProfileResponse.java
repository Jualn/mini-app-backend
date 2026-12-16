package cn.jualn.miniapp.module.admin.auth.web;

import java.util.List;

@com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
public record AdminLoginProfileResponse(String id, String displayName, String avatarText, String roleCode,
        String roleLabel, List<String> permissions, String authorizationModel) {}
