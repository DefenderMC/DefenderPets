package smp.defender.pets;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.*;
import com.github.retrooper.packetevents.protocol.entity.data.*;
import com.github.retrooper.packetevents.protocol.entity.wolfvariant.*;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.*;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientInteractEntity;
import com.github.retrooper.packetevents.wrapper.play.server.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.*;
import org.bukkit.entity.*;

/**
 * Closed eyes, nothing at all below a body of its own, and a normal wolf for players without the texture pack. Only what is sent changes. The dog on the server always keeps its own fur,
 * so nothing can go wrong with it when this plugin is ever taken away.
 */
final class PacketEyes extends PacketListenerAbstract implements Eyes {
    /** Where the fur is in the data of a wolf (Wolf.DATA_VARIANT_ID in 26.3). Learned again from the messages of the server. */
    private volatile int index = 23;
    /** Sleeping dogs: the number of the entity and the fur with closed eyes. */
    private final Map<Integer, String> shut = new ConcurrentHashMap<>();
    /** Dogs with a body of their own. */
    private final Set<Integer> hidden = ConcurrentHashMap.newKeySet();
    /** Tame and sitting are in the same number, so far before the fur (TamableAnimal.DATA_FLAGS_ID). */
    private static final int FLAGS = 5, TAME = 4;
    private final Set<UUID> bare = ConcurrentHashMap.newKeySet();
    /** The box around a body, and the wolf that is meant. */
    private final Map<Integer, Integer> boxes = new ConcurrentHashMap<>();
    private final Logger log;
    private volatile boolean broken;

    PacketEyes(Logger log) { this.log = log; }
    static Eyes start(Logger log) { PacketEyes e = new PacketEyes(log); PacketEvents.getAPI().getEventManager().registerListener(e); return e; }
    @Override public void stop() { PacketEvents.getAPI().getEventManager().unregisterListener(this); }
    @Override public int shown() { return shut.size(); }

    @Override public boolean hides() { return !broken; }

    @Override public void onPacketSend(PacketSendEvent e) {
        if (broken || shut.isEmpty() && bare.isEmpty() && hidden.isEmpty()) return;
        try {
            if (e.getPacketType() == PacketType.Play.Server.ENTITY_EQUIPMENT) { if (!hidden.isEmpty()) armour(e); return; }
            if (e.getPacketType() != PacketType.Play.Server.ENTITY_METADATA) return;
            WrapperPlayServerEntityMetadata p = new WrapperPlayServerEntityMetadata(e);
            UUID id = e.getUser().getUUID();
            List<EntityData<?>> now = change(p, shut.get(p.getEntityId()), hidden.contains(p.getEntityId()), id != null && bare.contains(id));
            if (now != null) { p.setEntityMetadata(now); e.markForReEncode(true); }
        } catch (RuntimeException x) { off(x); }
    }
    /**
     * A right-click on the box around a body goes on as a click on the wolf in it. So the game, this plugin and every other one do with it what they always do: feeding, dyes, a lead,
     * a name tag. Hitting is not changed here, because that first has to know what is in front (DefenderPets.onHit).
     */
    @Override public void onPacketReceive(PacketReceiveEvent e) {
        if (boxes.isEmpty() || e.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;
        try {
            WrapperPlayClientInteractEntity p = new WrapperPlayClientInteractEntity(e);
            if (through(p)) e.markForReEncode(true);
        } catch (RuntimeException x) { boxes.clear(); log.log(Level.WARNING, "Only the middle of a dog can be clicked with this version of the game or of PacketEvents", x); }
    }
    boolean through(WrapperPlayClientInteractEntity p) {
        Integer w = p.getAction() == WrapperPlayClientInteractEntity.InteractAction.ATTACK ? null : boxes.get(p.getEntityId());
        if (w == null) return false;
        p.setEntityId(w);
        return true;
    }
    @Override public void box(Interaction box, Wolf w) { if (w == null) boxes.remove(box.getEntityId()); else boxes.put(box.getEntityId(), w.getEntityId()); }
    void box(int box, int wolf) { boxes.put(box, wolf); }
    /** The armour of a wolf would hang in the air. */
    private void armour(PacketSendEvent e) {
        WrapperPlayServerEntityEquipment p = new WrapperPlayServerEntityEquipment(e);
        UUID id = e.getUser().getUUID();
        if (!hidden.contains(p.getEntityId()) || id != null && bare.contains(id)) return;
        p.setEquipment(nothing(p.getEquipment()));
        e.markForReEncode(true);
    }
    static List<Equipment> nothing(List<Equipment> all) { return all.stream().map(q -> new Equipment(q.getSlot(), ItemStack.EMPTY)).toList(); }
    /** What this player should see of a dog. */
    private String want(String is, String asleep, boolean hide, boolean noPack) { return noPack ? Fur.plain(asleep != null ? asleep : is) : hide ? Fur.NONE : asleep != null ? asleep : is; }
    /** @return the new list, or null when nothing changes */
    List<EntityData<?>> change(WrapperPlayServerEntityMetadata p, String asleep, boolean hide, boolean noPack) {
        List<EntityData<?>> all = p.getEntityMetadata(), now = new ArrayList<>(all);
        hide &= !noPack;
        int at = -1;
        for (int i = 0; i < all.size(); i++) if (all.get(i).getType() == EntityDataTypes.TYPED_WOLF_VARIANT) { at = i; index = all.get(i).getIndex(); }
        boolean changed = false;
        // A collar is only drawn on a tame one, and it would hang in the air.
        if (hide) for (int i = 0; i < all.size(); i++) if (all.get(i).getIndex() == index - FLAGS && all.get(i).getValue() instanceof Byte f && (f & TAME) != 0) { now.set(i, new EntityData<>(index - FLAGS, EntityDataTypes.BYTE, (byte) (f & ~TAME))); changed = true; }
        String was = at < 0 ? null : ((WolfVariant) all.get(at).getValue()).getName().toString();
        // A message without the fur changes nothing about it, but a whole new dog has to be told. That one always has its owner in it.
        if (at >= 0 || (asleep != null || hide) && all.size() >= 3) {
            String want = want(was == null ? "minecraft:pale" : was, asleep, hide, noPack);
            EntityData<?> d = want.equals(was) ? null : data(p, want);
            if (d != null) { if (at < 0) now.add(d); else now.set(at, d); changed = true; }
        }
        return changed ? now : null;
    }
    private EntityData<?> data(WrapperPlayServerEntityMetadata p, String name) {
        WolfVariant v = p.replaceRegistry(WolfVariants.getRegistry()).getByName(name);
        return v == null ? null : new EntityData<>(index, EntityDataTypes.TYPED_WOLF_VARIANT, v);
    }

    @Override public void shut(Wolf w, boolean on) {
        String closed = Fur.asleep(w.getVariant().getKey().toString());
        if (closed == null || broken) return;
        if (on) shut.put(w.getEntityId(), closed); else if (shut.remove(w.getEntityId()) == null) return;
        tell(w, false);
    }
    @Override public void hide(Wolf w, boolean on) {
        if (on ? broken || !hidden.add(w.getEntityId()) : !hidden.remove(w.getEntityId())) return;
        tell(w, true);
        if (!w.isValid() || w.getEquipment() == null) return;
        // This one goes through the listener above.
        org.bukkit.inventory.ItemStack a = w.getEquipment().getItem(org.bukkit.inventory.EquipmentSlot.BODY);
        if (!a.isEmpty()) for (Player p : w.getTrackedBy()) p.sendEquipmentChange(w, org.bukkit.inventory.EquipmentSlot.BODY, a);
    }
    /** Tells those who see the dog already. */
    private void tell(Wolf w, boolean collar) {
        if (!w.isValid()) return;
        try {
            String is = w.getVariant().getKey().toString();
            boolean hide = hidden.contains(w.getEntityId());
            for (Player p : w.getTrackedBy()) {
                User u = PacketEvents.getAPI().getPlayerManager().getUser(p);
                if (u == null) continue;
                // Sent past the listener, so it has to be right already.
                boolean noPack = bare.contains(p.getUniqueId());
                WrapperPlayServerEntityMetadata m = new WrapperPlayServerEntityMetadata(w.getEntityId(), List.of());
                m.setRegistryHolder(u);
                m.setClientVersion(u.getClientVersion());
                List<EntityData<?>> all = new ArrayList<>();
                EntityData<?> d = data(m, want(is, shut.get(w.getEntityId()), hide, noPack));
                if (d != null) all.add(d);
                if (collar) all.add(new EntityData<>(index - FLAGS, EntityDataTypes.BYTE, (byte) ((w.isSitting() ? 1 : 0) | (w.isTamed() && (!hide || noPack) ? TAME : 0))));
                if (all.isEmpty()) continue;
                m.setEntityMetadata(all);
                u.sendPacketSilently(m);
            }
        } catch (RuntimeException x) { off(x); }
    }
    @Override public boolean bare(Player p) { return bare.contains(p.getUniqueId()); }
    @Override public void pack(Player p, boolean has) { if (has) bare.remove(p.getUniqueId()); else bare.add(p.getUniqueId()); }
    @Override public void left(Player p) { bare.remove(p.getUniqueId()); }

    /** One warning and never again. Everything else goes on. */
    private void off(RuntimeException x) { broken = true; log.log(Level.WARNING, "Closed eyes and new bodies don't work with this version of the game or of PacketEvents. Dogs look like wolves", x); }
}
