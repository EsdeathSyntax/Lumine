package com.lumine.api;

public interface LuminePlugin {

    String getId();

    void registerBindings(BindingRegistry registry);
}
