package cn.jualn.miniapp.module.points.model.application;

import cn.jualn.miniapp.module.points.model.ledger.LedgerEntry;

public record ManagedLedgerEntry(LedgerEntry ledger,PointApplicationDetail application) {}
