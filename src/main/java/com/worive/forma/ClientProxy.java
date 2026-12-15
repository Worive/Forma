package com.worive.forma;

import com.worive.forma.client.EditorHooks;

import cpw.mods.fml.common.event.FMLInitializationEvent;

public class ClientProxy extends CommonProxy {

    @Override
    public void init(FMLInitializationEvent event) {
        super.init(event);
        EditorHooks.register();
    }
}
