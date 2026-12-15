package cn.jualn.miniapp.module.activity.model;

import java.util.Map;
import java.util.Set;

/** Authorized Activity listing scope by participation category. */
public record ActivityAdminScope(boolean platform, Map<String, Set<String>> organizations) {}
