package com.zendov.modulos.fotochecks.dtos;

public sealed interface BadgeExportResult permits BadgeExportResult.SyncPdf, BadgeExportResult.AsyncJob {
    record SyncPdf(byte[] pdf) implements BadgeExportResult {}
    record AsyncJob(BadgeExportJobStatusDTO job) implements BadgeExportResult {}
}
