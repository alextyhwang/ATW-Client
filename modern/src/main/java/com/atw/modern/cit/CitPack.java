package com.atw.modern.cit;

import com.atw.modern.game.Mc;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
//#if MC >= 12104
import net.minecraft.server.packs.metadata.MetadataSectionType;
//#else
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
//#endif
//#if MC >= 12005
import java.util.Optional;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.repository.PackSource;
//#endif
//#if MC >= 11903
import net.minecraft.server.packs.resources.IoSupplier;
//#endif
//#if MC >= 12111
import net.minecraft.resources.Identifier;
//#else
import net.minecraft.resources.ResourceLocation;
//#endif

/** The finished models as a resource pack in memory, and reading files out of the other packs. */
final class CitPack implements PackResources {
    private final Map<String, byte[]> files;

    CitPack(Map<String, byte[]> files) {
        this.files = files;
    }

    // ---- other packs

    /** Names of a pack's files below assets/minecraft/<folder>. */
    static List<String> list(PackResources pack, String folder) {
        List<String> out = new ArrayList<>();
        try {
            //#if MC >= 11903
            pack.listResources(PackType.CLIENT_RESOURCES, "minecraft", folder, (id, data) -> out.add(id.getPath()));
            //#elif MC >= 11900
            for (ResourceLocation id : pack.getResources(PackType.CLIENT_RESOURCES, "minecraft", folder, any -> true)) out.add(id.getPath());
            //#else
            for (ResourceLocation id : pack.getResources(PackType.CLIENT_RESOURCES, "minecraft", folder, Integer.MAX_VALUE, any -> true)) out.add(id.getPath());
            //#endif
        } catch (RuntimeException e) {
            System.out.println("[ATW] Custom item textures: a file name in " + folder + " has letters the game does not accept (" + e.getMessage() + ")");
        }
        return out;
    }

    /** A file below assets/<space>/, or null. */
    static byte[] read(PackResources pack, String space, String path) {
        try {
            //#if MC >= 11903
            IoSupplier<InputStream> data = pack.getResource(PackType.CLIENT_RESOURCES, Mc.id(space, path));
            if (data == null) return null;
            try (InputStream in = data.get()) {
                return in.readAllBytes();
            }
            //#else
            if (!pack.hasResource(PackType.CLIENT_RESOURCES, Mc.id(space, path))) return null;
            try (InputStream in = pack.getResource(PackType.CLIENT_RESOURCES, Mc.id(space, path))) {
                return in.readAllBytes();
            }
            //#endif
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    // ---- this one

    @Override
    public Set<String> getNamespaces(PackType type) {
        return type == PackType.CLIENT_RESOURCES ? Collections.singleton(Maker.SPACE) : Collections.emptySet();
    }

    @Override
    public void close() {}

    //#if MC >= 12104
    @Override
    public <T> T getMetadataSection(MetadataSectionType<T> type) {
        return null;
    }
    //#else
    @Override
    public <T> T getMetadataSection(MetadataSectionSerializer<T> type) {
        return null;
    }
    //#endif

    //#if MC >= 12005
    @Override
    public PackLocationInfo location() {
        return new PackLocationInfo("atw_item_textures", Mc.words("ATW item textures"), PackSource.BUILT_IN, Optional.empty());
    }
    //#elif MC >= 11903
    @Override
    public String packId() {
        return "atw_item_textures";
    }
    //#else
    @Override
    public String getName() {
        return "atw_item_textures";
    }
    //#endif

    //#if MC >= 12111
    @Override
    public IoSupplier<InputStream> getRootResource(String... path) {
        return null;
    }

    @Override
    public IoSupplier<InputStream> getResource(PackType type, Identifier id) {
        byte[] data = type == PackType.CLIENT_RESOURCES && id.getNamespace().equals(Maker.SPACE) ? files.get(id.getPath()) : null;
        return data == null ? null : () -> new ByteArrayInputStream(data);
    }

    @Override
    public void listResources(PackType type, String space, String folder, ResourceOutput out) {
        if (type == PackType.CLIENT_RESOURCES && space.equals(Maker.SPACE))
            files.forEach((path, data) -> {
                if (path.startsWith(folder + "/")) out.accept(Mc.id(space, path), () -> new ByteArrayInputStream(data));
            });
    }
    //#elif MC >= 11903
    @Override
    public IoSupplier<InputStream> getRootResource(String... path) {
        return null;
    }

    @Override
    public IoSupplier<InputStream> getResource(PackType type, ResourceLocation id) {
        byte[] data = type == PackType.CLIENT_RESOURCES && id.getNamespace().equals(Maker.SPACE) ? files.get(id.getPath()) : null;
        return data == null ? null : () -> new ByteArrayInputStream(data);
    }

    @Override
    public void listResources(PackType type, String space, String folder, ResourceOutput out) {
        if (type == PackType.CLIENT_RESOURCES && space.equals(Maker.SPACE))
            files.forEach((path, data) -> {
                if (path.startsWith(folder + "/")) out.accept(Mc.id(space, path), () -> new ByteArrayInputStream(data));
            });
    }
    //#else
    @Override
    public InputStream getRootResource(String name) throws IOException {
        throw new java.io.FileNotFoundException(name);
    }

    @Override
    public boolean hasResource(PackType type, ResourceLocation id) {
        return type == PackType.CLIENT_RESOURCES && id.getNamespace().equals(Maker.SPACE) && files.containsKey(id.getPath());
    }

    @Override
    public InputStream getResource(PackType type, ResourceLocation id) throws IOException {
        if (!hasResource(type, id)) throw new java.io.FileNotFoundException(id.toString());
        return new ByteArrayInputStream(files.get(id.getPath()));
    }
    //#endif

    //#if MC >= 11900 && MC < 11903
    @Override
    public Collection<ResourceLocation> getResources(PackType type, String space, String folder, Predicate<ResourceLocation> wanted) {
        List<ResourceLocation> out = new ArrayList<>();
        if (type == PackType.CLIENT_RESOURCES && space.equals(Maker.SPACE))
            for (String path : files.keySet()) if (path.startsWith(folder + "/") && wanted.test(Mc.id(space, path))) out.add(Mc.id(space, path));
        return out;
    }
    //#elif MC < 11900
    @Override
    public Collection<ResourceLocation> getResources(PackType type, String space, String folder, int depth, Predicate<String> wanted) {
        List<ResourceLocation> out = new ArrayList<>();
        if (type == PackType.CLIENT_RESOURCES && space.equals(Maker.SPACE))
            for (String path : files.keySet()) if (path.startsWith(folder + "/") && wanted.test(path.substring(path.lastIndexOf('/') + 1))) out.add(Mc.id(space, path));
        return out;
    }
    //#endif
}
