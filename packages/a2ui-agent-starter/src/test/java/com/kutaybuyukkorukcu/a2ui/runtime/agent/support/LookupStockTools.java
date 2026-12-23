package com.kutaybuyukkorukcu.a2ui.runtime.agent.support;

import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.ai.tool.annotation.Tool;

public class LookupStockTools {

    private final AtomicInteger calls = new AtomicInteger();
    private final boolean fail;

    public LookupStockTools() {
        this(false);
    }

    public LookupStockTools(boolean fail) {
        this.fail = fail;
    }

    public int calls() {
        return calls.get();
    }

    @Tool(name = "lookupStock", description = "Return the on-hand quantity for a sku")
    public String lookupStock() {
        calls.incrementAndGet();
        if (fail) {
            throw new IllegalStateException("inventory service unavailable");
        }
        return "sku=A1 qty=4";
    }
}
