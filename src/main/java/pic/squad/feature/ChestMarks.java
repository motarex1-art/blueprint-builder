package pic.squad.feature;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.serialization.Codec;

import net.minecraft.core.GlobalPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Which chests each player marked for /bag save all. Saved with the world. */
public class ChestMarks extends SavedData {
	private static final Codec<ChestMarks> CODEC = Codec.unboundedMap(Codec.STRING, GlobalPos.CODEC.listOf())
			.xmap(ChestMarks::new, ChestMarks::toMap);

	private static final SavedDataType<ChestMarks> TYPE = new SavedDataType<>(
			Identifier.fromNamespaceAndPath("worldbag", "chest_marks"),
			ChestMarks::new,
			CODEC,
			null
	);

	private final Map<UUID, Set<GlobalPos>> marks = new HashMap<>();

	public ChestMarks() {
	}

	private ChestMarks(Map<String, List<GlobalPos>> stored) {
		stored.forEach((id, list) -> {
			try {
				this.marks.put(UUID.fromString(id), new LinkedHashSet<>(list));
			} catch (IllegalArgumentException ignored) {
			}
		});
	}

	private Map<String, List<GlobalPos>> toMap() {
		Map<String, List<GlobalPos>> out = new HashMap<>();
		this.marks.forEach((id, set) -> {
			if (!set.isEmpty()) {
				out.put(id.toString(), new ArrayList<>(set));
			}
		});
		return out;
	}

	public static ChestMarks get(MinecraftServer server) {
		return server.getDataStorage().computeIfAbsent(TYPE);
	}

	public Set<GlobalPos> of(UUID player) {
		return this.marks.computeIfAbsent(player, id -> new LinkedHashSet<>());
	}

	public boolean add(UUID player, GlobalPos pos) {
		boolean added = this.of(player).add(pos);
		this.setDirty();
		return added;
	}

	public boolean remove(UUID player, GlobalPos pos) {
		boolean removed = this.of(player).remove(pos);
		this.setDirty();
		return removed;
	}

	public void clear(UUID player) {
		this.of(player).clear();
		this.setDirty();
	}
}
