package dev.nogadabot;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.P;
import dev.nogadabot.core.PathSearch;
import dev.nogadabot.core.RideSearch;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** 말을 몰아서 이동. 굽은 곳과 낭떠러지 옆에서는 천천히, 말이 다치면 멈춤 */
final class Rider {
	private static final Set<String> HORSES = Set.of("horse", "donkey", "mule", "skeleton_horse", "zombie_horse", "camel", "camel_husk");
	private static final TagKey<EntityType<?>> FLOATS = TagKey.create(Registries.ENTITY_TYPE, Identifier.withDefaultNamespace("can_float_while_ridden"));
	private static final int MAX_NODES = 60000;
	private static final int BUDGET = 1000;

	private final Bot bot;
	private final LivingEntity mount;
	private Goal goal;
	private Walker.State state = Walker.State.IDLE;
	private RideSearch search;
	private boolean reached;
	private List<P> path = List.of();
	private int index;
	/** 달리면서 다시 찾는 길 */
	private RideSearch detour;
	private int clock;
	private int still;
	/** 같은 점을 향해 간 틱. 벽 모서리에서 왔다 갔다만 하는 걸 알아챔 */
	private int same;
	/** 뛰려고 힘을 모은 틱. 0이면 안 뛰는 중 */
	private int charge;
	private int air;
	private RideSearch.Mount able;
	private int retries;
	private int progress;
	private int partials;
	private double lastLeft = Double.MAX_VALUE;
	private double lastX;
	private double lastZ;
	/** 가다가 막혔던 자리 */
	private final Set<P> bad = new HashSet<>();
	/** 길 문제가 아닌 다른 이유로 멈췄으면 그 이유 */
	String problem;

	Rider(Bot bot) {
		this.bot = bot;
		this.mount = (LivingEntity) bot.player().getVehicle();
		lastX = mount.getX();
		lastZ = mount.getZ();
	}

	static boolean horse(Entity e) {
		return e instanceof LivingEntity && HORSES.contains(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath());
	}

	/** 길들이고 안장을 얹은 말을 직접 몰고 있는지 */
	static boolean mounted(Bot bot) {
		Entity v = bot.player().getVehicle();
		return horse(v) && v.getControllingPassenger() == bot.player();
	}

	boolean alive() {
		return mount.isAlive() && !mount.isRemoved();
	}

	Walker.State state() {
		return state;
	}

	void go(Goal goal) {
		this.goal = goal;
		able = able();
		startSearch();
	}

	private RideSearch.Mount able() {
		// 말 발밑에서 탄 사람 머리까지
		int height = Math.max(3, (int) Math.ceil(bot.player().getEyeY() - mount.getY() + 0.2));
		boolean camel = BuiltInRegistries.ENTITY_TYPE.getKey(mount.getType()).getPath().startsWith("camel");
		// 끝까지 힘을 모아 뛰었을 때 높이. 낙타는 위로 안 뜀
		double high = 0;
		for (double v = mount.getAttributeValue(Attributes.JUMP_STRENGTH); v > 0; v = (v - 0.08) * 0.98) high += v;
		boolean swims = BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(mount.getType()).is(FLOATS);
		return new RideSearch.Mount(height, camel ? 1 : Math.clamp((int) (high - 0.2), 1, 3), swims);
	}

	private PathSearch.Cost cost() {
		PathSearch.Cost avoid = bot.avoid();
		if (avoid == null && bad.isEmpty()) return null;
		return (x, y, z) -> (avoid == null ? 0 : avoid.at(x, y, z)) + (bad.contains(new P(x, y, z)) ? 40 : 0);
	}

	private RideSearch searchFrom(P start) {
		return new RideSearch(bot.grid, start, goal, able, MAX_NODES, cost());
	}

	private void startSearch() {
		search = searchFrom(corner());
		detour = null;
		state = Walker.State.SEARCH;
	}

	/** 지금 말이 있는 자리에서 가장 가까운, 설 수 있는 모서리 */
	private P corner() {
		int x = (int) Math.round(mount.getX());
		int z = (int) Math.round(mount.getZ());
		int y = (int) Math.floor(mount.getY() + 0.01);
		P best = new P(x, y, z);
		double bestD = 3;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				for (int dy = 1; dy >= -2; dy--) {
					if (RideSearch.spot(bot.grid, x + dx, y + dy, z + dz, able) < 0) continue;
					double d = Math.hypot(x + dx - mount.getX(), z + dz - mount.getZ()) + Math.abs(y + dy - mount.getY());
					if (d < bestD) {
						bestD = d;
						best = new P(x + dx, y + dy, z + dz);
					}
				}
			}
		}
		return best;
	}

	Walker.State tick() {
		clock++;
		// 쫓아오는 게 없는데 말 피가 적으면 더 다치기 전에 멈춤. 쫓기는 중이면 계속 달려서 떼어냄
		if (mount.getHealth() <= Math.max(4, mount.getMaxHealth() * 0.3) && !bot.threatened()) {
			problem = "말 피가 적어서 멈췄어요 (" + Math.round(mount.getHealth()) + "/" + Math.round(mount.getMaxHealth()) + "). 황금 당근이나 밀을 먹여 주세요";
			state = Walker.State.FAIL;
			return state;
		}
		if (state == Walker.State.SEARCH) searching();
		if (state == Walker.State.WALK) riding();
		lastX = mount.getX();
		lastZ = mount.getZ();
		return state;
	}

	private void searching() {
		if (!search.run(BUDGET)) return;
		List<P> found = search.path();
		reached = search.found();
		if (!reached) {
			P end = found.get(found.size() - 1);
			double left = goal.left(end.x(), end.y(), end.z());
			// 못 가더라도 가장 가까운 데까지는 감
			if (found.size() < 5 || left > lastLeft - 3 || ++partials > 60) {
				state = Walker.State.FAIL;
				return;
			}
			lastLeft = left;
		}
		path = found;
		index = Math.min(1, path.size() - 1);
		progress = 0;
		still = 0;
		same = 0;
		state = Walker.State.WALK;
	}

	private void retry() {
		if (++retries > 8) {
			state = Walker.State.FAIL;
			return;
		}
		lastLeft = Double.MAX_VALUE;
		startSearch();
	}

	private boolean passed(int i) {
		P b = path.get(i);
		double dx = mount.getX() - b.x();
		double dz = mount.getZ() - b.z();
		double d = Math.hypot(dx, dz);
		if (Math.abs(mount.getY() - b.y()) > 1.3) return false;
		if (d < 0.55) return true;
		if (i == 0 || d > 1.3) return false;
		P a = path.get(i - 1);
		return dx * (b.x() - a.x()) + dz * (b.z() - a.z()) >= 0;
	}

	private void riding() {
		int last = path.size() - 1;
		while (index < last && passed(index)) {
			index++;
			same = 0;
			air = 0;
			charge = 0;
		}
		if (index > progress + 8) {
			progress = index;
			retries = 0;
		}
		P to = path.get(index);
		double d = Math.hypot(to.x() - mount.getX(), to.z() - mount.getZ());
		if (index == last && (passed(index) || d < 0.8)) {
			if (reached) state = Walker.State.DONE;
			else startSearch();
			return;
		}
		if (d > 4 || mount.getY() < to.y() - 2.5) {
			retry();
			return;
		}
		// 바로 앞이 바뀌었으면 (누가 막았거나 용암이 흘러옴) 다시
		for (int i = index; i <= Math.min(last, index + 3); i++) {
			P c = path.get(i);
			if (RideSearch.spot(bot.grid, c.x(), c.y(), c.z(), able) < 0) {
				if (i > 0) retry();
				return;
			}
		}
		if (jumping(to)) return;
		dodge();

		// 곧은 길에서만 다음 점을 미리 봄. 꺾이는 데서 미리 돌면 벽 모서리에 걸림
		int aim = index < last && d < 1.2 && straight(index) ? index + 1 : index;
		P at = path.get(aim);
		float off = bot.look.walkTo(at.x(), at.z());
		double speed = Math.hypot(mount.getX() - lastX, mount.getZ() - lastZ);
		if (off < 50 && speed < limit(aim)) {
			bot.input.forward = true;
			still = speed < 0.03 ? still + 1 : 0;
		}
		if (still > 25 || ++same > 100) {
			still = 0;
			same = 0;
			bad.add(to);
			retry();
		}
	}

	private boolean straight(int i) {
		if (i == 0) return true;
		P a = path.get(i - 1);
		P b = path.get(i);
		P c = path.get(i + 1);
		return c.x() - b.x() == b.x() - a.x() && c.z() - b.z() == b.z() - a.z();
	}

	/** 두 칸 넘게 높은 곳: 벽 앞에서 힘을 끝까지 모았다가 뛰어오름. 하는 중이면 true */
	private boolean jumping(P to) {
		P from = path.get(Math.max(0, index - 1));
		if (to.y() - from.y() < 2) {
			charge = 0;
			return false;
		}
		float off = bot.look.walkTo(to.x() + (to.x() - from.x()), to.z() + (to.z() - from.z()));
		if (air > 0) {
			// 뛰어오르는 동안 앞으로
			air--;
			bot.input.forward = true;
			if (air == 0) {
				bad.add(to);
				retry();
			}
			return true;
		}
		double d = Math.hypot(from.x() - mount.getX(), from.z() - mount.getZ());
		if (charge == 0 && d > 0.5) {
			// 벽 앞 가운데로
			if (bot.look.walkTo(from.x(), from.z()) < 50 && Math.hypot(mount.getX() - lastX, mount.getZ() - lastZ) < 0.12) bot.input.forward = true;
			if (++still > 60) {
				still = 0;
				bad.add(to);
				retry();
			}
			return true;
		}
		still = 0;
		if (off > 8) return true;
		if (++charge <= 11) {
			bot.input.jump = true;
		} else {
			charge = 0;
			air = 40;
			bot.input.forward = true;
		}
		return true;
	}

	/** 앞이 곧고 안전한 만큼만 빠르게 */
	private double limit(int aim) {
		int last = path.size() - 1;
		P a = path.get(Math.max(0, aim - 1));
		P b = path.get(aim);
		int run = 0;
		for (int i = aim; i < last && run < 10; i++, run++) {
			P c = path.get(i);
			P n = path.get(i + 1);
			if (n.x() - c.x() != b.x() - a.x() || n.z() - c.z() != b.z() - a.z() || c.y() - n.y() > 1) break;
		}
		double v = 0.16 + 0.07 * run;
		for (int i = Math.max(0, aim - 1); i <= Math.min(last, aim + 4); i++) {
			P c = path.get(i);
			if (RideSearch.spot(bot.grid, c.x(), c.y(), c.z(), able) >= 1.5) v = Math.min(v, 0.2);
		}
		return v;
	}

	/** 앞길 가까이에 몬스터가 나타나면, 멈추지 않고 달리면서 돌아가는 길을 찾음 */
	private void dodge() {
		if (detour != null) {
			if (!detour.run(BUDGET)) return;
			List<P> found = detour.path();
			boolean ok = detour.found();
			detour = null;
			if (!ok && found.size() < 12) return;
			int near = 0;
			double best = 3;
			for (int i = 0; i < Math.min(found.size(), 40); i++) {
				double d = Math.hypot(found.get(i).x() - mount.getX(), found.get(i).z() - mount.getZ());
				if (d < best) {
					best = d;
					near = i;
				}
			}
			if (best >= 3) return;
			path = found;
			reached = ok;
			index = Math.min(near + 1, path.size() - 1);
			progress = index;
			return;
		}
		if (clock % 30 != 0 || !bot.threatened()) return;
		PathSearch.Cost c = bot.avoid();
		if (c == null) return;
		for (int i = index; i < Math.min(path.size(), index + 16); i++) {
			P p = path.get(i);
			if (c.at(p.x(), p.y(), p.z()) > 5) {
				detour = searchFrom(corner());
				return;
			}
		}
	}
}
