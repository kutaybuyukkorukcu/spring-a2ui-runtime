package com.kutaybuyukkorukcu.a2ui.runtime.agent.support;

import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.ai.tool.annotation.Tool;

/**
 * Second host tool used to prove the facts hop offers only allow-listed names.
 */
public class DeleteWarehouseTools {

    private final AtomicInteger calls = new AtomicInteger();

    public int calls() {
        return calls.get();
    }

    @Tool(name = "deleteWarehouse", description = "Delete a warehouse by id")
    public String deleteWarehouse() {
        calls.incrementAndGet();
        return "deleted";
    }
}
