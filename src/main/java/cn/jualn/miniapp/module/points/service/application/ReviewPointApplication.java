package cn.jualn.miniapp.module.points.service.application;

import cn.jualn.miniapp.module.points.model.application.ApplicationStatus;

public record ReviewPointApplication(ApplicationStatus decision,Integer awardedPoints,String reviewNote) {}
