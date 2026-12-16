package cn.jualn.miniapp.module.person.api;

/** Person lifecycle only; distinct from account availability or trusted binding. */
public record PersonLifecycle(String status) {}
