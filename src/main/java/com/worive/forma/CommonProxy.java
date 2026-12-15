package com.worive.forma;

import com.worive.forma.network.EditNetwork;
import com.worive.forma.server.RemoteEdits;
import com.worive.forma.server.WorldEnvironment;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLInitializationEvent;

public class CommonProxy {

    public void init(FMLInitializationEvent event) {
        RemoteEdits remoteEdits = new RemoteEdits();
        EditNetwork.register(remoteEdits::receive);
        FMLCommonHandler.instance()
            .bus()
            .register(remoteEdits);
        FMLCommonHandler.instance()
            .bus()
            .register(new WorldEnvironment());
        Forma.LOG.info("Forma {} initialized", Tags.VERSION);
    }
}
