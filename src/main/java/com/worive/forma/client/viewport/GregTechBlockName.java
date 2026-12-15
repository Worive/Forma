package com.worive.forma.client.viewport;

import net.minecraft.util.EnumChatFormatting;

import com.worive.forma.client.editor.EditorState.Target;

final class GregTechBlockName {

    private GregTechBlockName() {}

    // Machine block metadata describes the casing. Only the synced meta tile knows the machine name.
    static Target identify(Target target, Object tile) {
        if (!"gregtech:gt.blockmachines".equals(target.registry)) return target;
        String name = "GregTech machine";
        if (tile != null) {
            try {
                Object meta = tile.getClass()
                    .getMethod("getMetaTileEntity")
                    .invoke(tile);
                if (meta != null && meta.getClass()
                    .getMethod("getLocalName")
                    .invoke(meta) instanceof String local) {
                    String plain = EnumChatFormatting.getTextWithoutFormattingCodes(local)
                        .trim();
                    if (!plain.isEmpty() && !plain.endsWith(".name")) name = plain;
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                // A tile can still be waiting for client synchronization.
            }
        }
        return name.equals(target.name) ? target : new Target(target.position, name, target.registry, target.metadata);
    }
}
