package com.farm2.llm.client.handle.inter;

import com.farm2.llm.client.handle.impl.LlmMessageMainHandle;

public interface EmitHandle {

    public void handle(LlmMessageMainHandle sender);
}
