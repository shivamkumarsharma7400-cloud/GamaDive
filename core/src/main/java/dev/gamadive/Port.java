package dev.gamadive;

import java.util.function.*;

public interface Port {
    void show(String status,String transcript);
    void mic(Consumer<byte[]> audio) throws Exception;
    default void callout(String message){}
    default String capabilities(){return "click, drag, scroll, type, mark";}
    default void handoff(){}
    default void silence(){}
    void release();
    void endCapture();
    byte[] frame() throws Exception;
    void approve(Action a, Consumer<Boolean> decision);
    void execute(Action a,BooleanSupplier active) throws Exception;
    default String context(){return "";}
    default boolean requiresConsent(){return false;}
    default void closed(){}
}

