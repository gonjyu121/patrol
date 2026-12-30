package dev.gonjy.patrolspectator;

import com.google.common.collect.ImmutableMultimap;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/** Paper 26.3 Mojang mappings. Only the viewer connection receives these packets. */
final class EchoPackets {
    private static final String GAME = "net.minecraft.network.protocol.game.Clientbound";
    private static final String INFO = GAME + "PlayerInfoUpdatePacket";
    private final Object connection;
    private final java.lang.reflect.Method send;
    private final UUID profileId = UUID.randomUUID();
    private final int id;
    private final Object removeEntity;
    private final Object removeProfile;

    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(name);
    }

    @SuppressWarnings("deprecation")
    EchoPackets(Player viewer) throws ReflectiveOperationException {
        this(connectionOf(viewer), Bukkit.getUnsafe().nextEntityId(viewer.getWorld()));
    }

    private static Object connectionOf(Player viewer) throws ReflectiveOperationException {
        Object handle = viewer.getClass().getMethod("getHandle").invoke(viewer);
        return handle.getClass().getField("connection").get(handle);
    }

    EchoPackets(Object connection, int id) throws ReflectiveOperationException {
        this.connection = connection;
        send = connection.getClass().getMethod("send", type("net.minecraft.network.protocol.Packet"));
        this.id = id;
        removeEntity = type(GAME + "RemoveEntitiesPacket").getConstructor(int[].class).newInstance(new int[]{id});
        removeProfile = type(GAME + "PlayerInfoRemovePacket").getConstructor(List.class).newInstance(List.of(profileId));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    void spawn(TouristLocation spot, EchoAppearance echo) throws ReflectiveOperationException {
        Class<?> property = type("com.mojang.authlib.properties.Property");
        Object texture = property.getConstructor(String.class, String.class, String.class)
                .newInstance("textures", echo.texture(), echo.signature());
        Class<?> properties = type("com.mojang.authlib.properties.PropertyMap");
        Object map = properties.getConstructor(com.google.common.collect.Multimap.class)
                .newInstance(ImmutableMultimap.of("textures", texture));
        Class<?> profile = type("com.mojang.authlib.GameProfile");
        Object skin = profile.getConstructor(UUID.class, String.class, properties)
                .newInstance(profileId, "Echo" + profileId.toString().substring(0, 8), map);
        Class<?> mode = type("net.minecraft.world.level.GameType");
        Class<?> entry = type(INFO + "$Entry");
        Object info = entry.getConstructor(UUID.class, profile, boolean.class, int.class, mode,
                type("net.minecraft.network.chat.Component"), boolean.class, int.class,
                type("net.minecraft.network.chat.RemoteChatSession$Data"))
                .newInstance(profileId, skin, false, 0, mode.getField("SURVIVAL").get(null), null, true, 0, null);
        Class action = type(INFO + "$Action");
        EnumSet actions = EnumSet.of(Enum.valueOf(action, "ADD_PLAYER"), Enum.valueOf(action, "UPDATE_LISTED"));
        Class<?> entity = type("net.minecraft.world.entity.EntityType");
        Class<?> vec = type("net.minecraft.world.phys.Vec3");
        Object spawn = type(GAME + "AddEntityPacket").getConstructor(int.class, UUID.class, double.class,
                double.class, double.class, float.class, float.class, entity, int.class, vec, double.class)
                .newInstance(id, profileId, spot.x, spot.y, spot.z, spot.pitch, spot.yaw,
                        type("net.minecraft.world.entity.EntityTypes").getField("PLAYER").get(null),
                        0, vec.getField("ZERO").get(null), (double) spot.yaw);
        send.invoke(connection, type(INFO).getConstructor(EnumSet.class, entry).newInstance(actions, info));
        send.invoke(connection, spawn);
        equip(echo.gear());
        look(spot.yaw, spot.pitch);
    }

    private void equip(List<String> gear) throws ReflectiveOperationException {
        String[] slots = {"MAINHAND", "OFFHAND", "FEET", "LEGS", "CHEST", "HEAD"};
        List<Object> pairs = new ArrayList<>();
        for (int i = 0; i < Math.min(gear.size(), slots.length); i++) {
            Material material = Material.getMaterial(gear.get(i));
            if (material == null || material.isAir() || !material.isItem()) continue;
            Object stack = type("org.bukkit.craftbukkit.inventory.CraftItemStack")
                    .getMethod("asNMSCopy", ItemStack.class).invoke(null, ItemStack.of(material));
            Object slot = type("net.minecraft.world.entity.EquipmentSlot").getField(slots[i]).get(null);
            pairs.add(type("com.mojang.datafixers.util.Pair").getMethod("of", Object.class, Object.class)
                    .invoke(null, slot, stack));
        }
        if (!pairs.isEmpty()) send.invoke(connection, type(GAME + "SetEquipmentPacket")
                .getConstructor(int.class, List.class).newInstance(id, pairs));
    }

    void look(float yaw, float pitch) throws ReflectiveOperationException {
        byte angle = (byte) Math.floor(yaw * 256 / 360);
        send.invoke(connection, type(GAME + "MoveEntityPacket$Rot")
                .getConstructor(int.class, byte.class, byte.class, boolean.class)
                .newInstance(id, angle, (byte) (pitch * 256 / 360), true));
        // Decode the head packet directly, without constructing an Entity.
        Class<?> buffer = type("io.netty.buffer.ByteBuf");
        Object bytes = type("io.netty.buffer.Unpooled").getMethod("buffer", int.class).invoke(null, 6);
        try {
            Class<?> buf = type("net.minecraft.network.FriendlyByteBuf");
            Object data = buf.getConstructor(buffer).newInstance(bytes);
            buf.getMethod("writeVarInt", int.class).invoke(data, id);
            buf.getMethod("writeByte", int.class).invoke(data, (int) angle);
            var constructor = type(GAME + "RotateHeadPacket").getDeclaredConstructor(buf);
            constructor.setAccessible(true);
            send.invoke(connection, constructor.newInstance(data));
        } finally {
            buffer.getMethod("release").invoke(bytes);
        }
    }

    void remove() throws ReflectiveOperationException {
        try {
            send.invoke(connection, removeEntity);
        } finally {
            send.invoke(connection, removeProfile);
        }
    }
}
