package com.farm2.llm.client.handle.inter;

public interface Farm2LlmMessageHandleInter {

    public void onMsg(String msg);

    public void onClosed();

    public void onError(Throwable throwable, String s);
}
