package dev.gonjy.patrolspectator;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.PlayerInventory;

import java.util.List;
import java.util.UUID;

record EchoAppearance(UUID owner, String texture, String signature, List<String> gear) {
    static EchoAppearance capture(Player player) {
        try {
            var skin = player.getPlayerProfile().getProperties().stream()
                    .filter(p -> p.getName().equals("textures") && p.getSignature() != null)
                    .findFirst().orElse(null);
            if (skin == null) return null;
            PlayerInventory inv = player.getInventory();
            return new EchoAppearance(player.getUniqueId(), skin.getValue(), skin.getSignature(),
                    java.util.stream.Stream.of(inv.getItemInMainHand(), inv.getItemInOffHand(),
                            inv.getBoots(), inv.getLeggings(), inv.getChestplate(), inv.getHelmet())
                            .map(item -> item == null ? "AIR" : item.getType().name()).toList());
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    void save(ConfigurationSection section) {
        section.set("texture", texture);
        section.set("signature", signature);
        section.set("gear", gear);
    }

    static EchoAppearance read(UUID owner, ConfigurationSection parent) {
        ConfigurationSection section = parent.getConfigurationSection("echo");
        if (section == null) return null;
        String texture = section.getString("texture", "");
        String signature = section.getString("signature", "");
        if (texture.isBlank() || signature.isBlank() || texture.length() > 16384 || signature.length() > 4096)
            return null;
        return new EchoAppearance(owner, texture, signature, section.getStringList("gear").stream().limit(6).toList());
    }
}
