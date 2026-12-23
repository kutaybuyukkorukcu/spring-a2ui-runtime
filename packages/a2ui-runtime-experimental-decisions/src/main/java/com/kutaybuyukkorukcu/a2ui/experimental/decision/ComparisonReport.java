package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import java.util.List;
import java.util.Locale;

public record ComparisonReport(
        boolean liveCalls,
        int cases,
        int repeats,
        double hostAccuracy,
        double decisionAccuracy,
        double plannerAccuracy,
        double decisionDeterminism,
        double plannerDeterminism,
        double hostP50Ms,
        double decisionP50Ms,
        double plannerP50Ms,
        double decisionUsdPerCall,
        double plannerUsdPerCall,
        String decisionProvider,
        String plannerProvider,
        List<String> misses,
        String notes) {

    public String summary() {
        return String.format(
                Locale.ROOT,
                "live=%s cases=%d repeats=%d hostAcc=%.3f decisionAcc=%.3f plannerAcc=%.3f "
                        + "decisionDet=%.3f plannerDet=%.3f hostP50Ms=%.3f decisionP50Ms=%.3f plannerP50Ms=%.3f "
                        + "decisionUsd=%.8f plannerUsd=%.8f decisionProvider=%s plannerProvider=%s misses=%s notes=%s",
                liveCalls,
                cases,
                repeats,
                hostAccuracy,
                decisionAccuracy,
                plannerAccuracy,
                decisionDeterminism,
                plannerDeterminism,
                hostP50Ms,
                decisionP50Ms,
                plannerP50Ms,
                decisionUsdPerCall,
                plannerUsdPerCall,
                decisionProvider,
                plannerProvider,
                misses,
                notes);
    }
}
