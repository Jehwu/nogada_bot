package dev.nogadabot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import dev.nogadabot.core.Goal;
import dev.nogadabot.core.Grid;
import dev.nogadabot.core.P;
import dev.nogadabot.core.PathSearch;
import dev.nogadabot.core.Sight;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;

/** 안 죽기. 작업보다 항상 먼저 돌고, 할 일이 있으면 true를 돌려서 작업을 멈춤 */
final class Survival {
	private enum Kind { MELEE, RANGED, CREEPER, BOSS }

	/** 먼저 안 건드리면 안 덤비는 몬스터이고 지금 화나지 않았는지 */
	static boolean isPeaceful(Entity e) {
		return e instanceof Mob m && NEUTRAL.contains(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath())
				&& !m.isAggressive() && !BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().endsWith("spider");
	}

	private record Threat(Mob mob, Kind kind, double dist) {}

	private record Sighting(Vec3 pos, int time) {}

	private static final Set<String> RANGED = Set.of("skeleton", "stray", "bogged", "parched", "pillager", "witch", "blaze");
	/** 싸우지 않고 도망가는 것들 */
	private static final Set<String> BOSSES = Set.of("warden", "ravager", "evoker", "vindicator", "illusioner", "piglin_brute",
			"wither", "elder_guardian", "guardian", "breeze", "creaking", "ghast");
	/** 먼저 건드리지 않으면 안 덤비는 것들 */
	private static final Set<String> NEUTRAL = Set.of("enderman", "zombified_piglin", "piglin", "spider", "cave_spider");

	private static final float LOW = 8;
	private static final float CRITICAL = 4;
	private static final float HEALED = 16;
	private static final int MANY = 3;

	private final Bot bot;
	private final Walker walker;
	private final Map<Integer, Integer> seen = new HashMap<>();
	private List<Threat> threats = List.of();
	private int clock;
	private int calm = 100;
	private String status = "";
	private boolean danger;

	/** 최근에 본 몬스터 위치. 다시 길을 찾을 때 돌아가려고 기억 */
	private final Map<Integer, Sighting> sightings = new HashMap<>();
	/** 못 닿는 곳에 있어서 당분간 무시할 몬스터와 그 시한 */
	private final Map<Integer, Integer> ignored = new HashMap<>();
	private boolean chasing;
	private int chaseTimer;
	private int standoff;
	private int standoffId = -1;
	private float standoffHealth;
	private Vec3 standoffPos = Vec3.ZERO;
	private int creeperTime;
	private int bossTime;
	private int crowdTime;
	private int crowdRuns;
	private boolean crowdRunning;
	private int fleeTimer;
	private boolean fleeing;
	private int cornered;
	private boolean hiding;
	private int hideTimer;
	private int noHide;
	private int eatTimer;
	private boolean eating;
	private int blockTimer;
	private int resting;
	private boolean saidRest;
	private int sealFails;

	private final List<P> sealed = new ArrayList<>();
	private boolean unsealing;
	private boolean sealing;
	private int sealTimer;
	private int healTimer;

	Survival(Bot bot) {
		this.bot = bot;
		this.walker = new Walker(bot);
	}

	String status() {
		return status;
	}

	boolean danger() {
		return danger;
	}

	private boolean busy(String s, boolean dangerous) {
		status = s;
		danger = dangerous;
		return true;
	}

	boolean tick() {
		clock++;
		if (noHide > 0) noHide--;
		LocalPlayer p = bot.player();
		scan();
		float hp = p.getHealth() + p.getAbsorptionAmount();
		Threat near = threats.isEmpty() ? null : threats.get(0);
		calm = near == null ? calm + 1 : 0;
		danger = false;

		if (lastResort(hp, near)) return true;
		offhand(hp);
		if (lava()) return busy("용암 피하는 중", true);
		if (p.isUnderWater() && p.getAirSupply() < 120) {
			bot.input.jump = true;
			return busy("숨 쉬러 올라가는 중", true);
		}

		if (sealing) return sealUp(hp);
		if (!sealed.isEmpty()) return inside(hp);
		if (plugAt != null) return plugUp();

		if (near != null) {
			if (!bot.task().holdsGround()) eating = false;
			resting = 0;
			watchStandoff(near);
			Boolean did = react(hp, near);
			if (did != null) return did;
		} else {
			stopMoving();
		}
		return recover(hp, near);
	}

	private void stopMoving() {
		if (fleeing || hiding || chasing) walker.stop();
		fleeing = false;
		hiding = false;
		chasing = false;
		cornered = 0;
		blockTimer = 0;
		crowdRunning = false;
	}

	/** 서로 못 닿은 채 8초 넘게 대치하면 그 몬스터는 무시하고 하던 일을 함 */
	private void watchStandoff(Threat near) {
		Vec3 pos = bot.player().position();
		if (near.mob.getId() != standoffId || near.mob.getHealth() < standoffHealth || pos.distanceTo(standoffPos) > 3) {
			standoffId = near.mob.getId();
			standoffHealth = near.mob.getHealth();
			standoffPos = pos;
			standoff = 0;
		} else if (++standoff > 160) {
			standoff = 0;
			ignore(near);
		}
	}

	private void ignore(Threat t) {
		ignored.put(t.mob.getId(), clock + 600);
	}

	// ───────── 감지 ─────────

	private void scan() {
		LocalPlayer p = bot.player();
		List<Threat> list = new ArrayList<>();
		for (Entity e : bot.level().entitiesForRendering()) {
			if (!(e instanceof Mob m) || !(e instanceof Enemy) || !m.isAlive()) continue;
			double d = m.distanceTo(p);
			if (d > 28) continue;
			String id = BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).getPath();
			if (NEUTRAL.contains(id) && !m.isAggressive() && !(d < 3.5 && p.hurtTime > 0)) continue;
			// 벽 너머에 있는 건 무시. 방금까지 보였으면 2초 동안 기억
			if (p.hasLineOfSight(m)) seen.put(m.getId(), clock);
			// 피가 적거나, 코앞까지 와서 때리면 무시하던 것도 다시 상대함
			if (ignored.getOrDefault(m.getId(), 0) > clock && !(d <= 3.5 && p.hurtTime > 0) && p.getHealth() > LOW) continue;
			Integer last = seen.get(m.getId());
			if (last == null || clock - last > 40) continue;
			Kind k = m instanceof Creeper ? Kind.CREEPER : BOSSES.contains(id) ? Kind.BOSS : RANGED.contains(id) ? Kind.RANGED : Kind.MELEE;
			list.add(new Threat(m, k, d));
			sightings.put(m.getId(), new Sighting(m.position(), clock));
		}
		list.sort(Comparator.comparingDouble(Threat::dist));
		threats = list;
		if (calm > 300) creeperTime = crowdRuns = bossTime = 0;
		if (clock % 200 == 0) ignored.values().removeIf(t -> t < clock);
		sightings.values().removeIf(v -> clock - v.time > 300);
		if (clock % 200 == 0) seen.values().removeIf(t -> clock - t > 40);
	}

	/** 방금 본 몬스터 근처는 돌아가게 하는 비용 */
	PathSearch.Cost avoid() {
		List<Vec3> at = sightings.values().stream().map(Sighting::pos).toList();
		if (at.isEmpty()) return null;
		return (x, y, z) -> {
			double c = 0;
			for (Vec3 v : at) {
				double d = Math.hypot(v.x - x - 0.5, v.z - z - 0.5) + Math.abs(v.y - y);
				if (d < 16) c += (16 - d) * 0.6;
			}
			return c;
		};
	}

	private Threat nearest(Kind k, double within) {
		for (Threat t : threats) if (t.kind == k && t.dist <= within) return t;
		return null;
	}

	// ───────── 최후의 수단, 토템, 방패 ─────────

	private boolean lastResort(float hp, Threat near) {
		LocalPlayer p = bot.player();
		if (Config.logout && near != null && !Inv.isTotem(p.getOffhandItem())) {
			// 워든은 한 대만 맞아도 죽을 수 있어서 피가 많아도 화난 채 가까이 오면 나감
			for (Threat t : threats) {
				if (!(t.mob instanceof net.minecraft.world.entity.monster.warden.Warden w) || t.dist > 8 || w.getClientAngerLevel() < 80) continue;
				bot.stop("워든이 가까이 와서 서버에서 나갔어요");
				p.connection.getConnection().disconnect(Component.literal("[노가다 봇] 화난 워든이 가까이 와서 서버에서 나왔어요"));
				return true;
			}
		}
		if (!Config.logout || hp > CRITICAL || Inv.isTotem(p.getOffhandItem())) return false;
		if ((near == null || near.dist > 10) && p.hurtTime == 0) return false;
		if (!sealed.isEmpty() && p.hurtTime == 0) return false;
		bot.stop("피가 너무 적어서 서버에서 나갔어요");
		p.connection.getConnection().disconnect(Component.literal("[노가다 봇] 피가 " + Math.round(hp) + " 남아서 서버에서 나왔어요"));
		return true;
	}

	private void offhand(float hp) {
		LocalPlayer p = bot.player();
		if (p.isUsingItem()) return;
		boolean hasTotem = Inv.isTotem(p.getOffhandItem());
		if (Config.totem && hp <= 10) {
			if (!hasTotem) {
				int t = bot.inv.find(Inv::isTotem);
				if (t >= 0) bot.inv.toOffhand(t);
			}
			return;
		}
		if (Config.shield && !Inv.isShield(p.getOffhandItem()) && (p.getOffhandItem().isEmpty() || hasTotem && hp >= HEALED)) {
			int s = bot.inv.find(i -> Inv.isShield(i) && Inv.usable(i));
			if (s >= 0) bot.inv.toOffhand(s);
		}
	}

	// ───────── 용암 ─────────

	private boolean lavaFlee;

	private boolean lava() {
		LocalPlayer p = bot.player();
		P h = bot.here();
		boolean touching = p.isInLava();
		boolean beside = false;
		for (int[] d : new int[][] {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
			for (int y = 0; y <= 1; y++) if ((bot.grid.at(h.x() + d[0], h.y() + y, h.z() + d[1]) & Grid.LAVA) != 0) beside = true;
		}
		if (!touching && !beside) {
			if (lavaFlee && walker.active() && walker.tick() == Walker.State.WALK) return true;
			lavaFlee = false;
			return false;
		}
		if (touching) bot.input.jump = true;
		if (!lavaFlee || !walker.active()) {
			lavaFlee = true;
			fleeing = false;
			chasing = false;
			walker.go(new Goal() {
				@Override
				public boolean done(int x, int y, int z) {
					for (int dx = -3; dx <= 3; dx++) {
						for (int dz = -3; dz <= 3; dz++) {
							for (int dy = -1; dy <= 2; dy++) if ((bot.grid.at(x + dx, y + dy, z + dz) & Grid.LAVA) != 0) return false;
						}
					}
					return true;
				}

				@Override
				public double left(int x, int y, int z) {
					return 0;
				}
			}, bot.grid, false, 3, 1500, null);
		}
		walker.tick();
		return walker.active() || touching;
	}

	// ───────── 몬스터 대응 ─────────

	/** null이면 할 일 없음 */
	private Boolean react(float hp, Threat near) {
		LocalPlayer p = bot.player();

		Threat boss = nearest(Kind.BOSS, 24);
		if (boss != null && Config.flee) {
			// 45초 넘게 못 떼어내면 점점 멀리 끌려가기만 하므로 최후의 수단으로 나감
			if (++bossTime > 900 && Config.logout) {
				bot.stop(josa(name(boss), "이", "가") + " 계속 쫓아와서 서버에서 나갔어요");
				p.connection.getConnection().disconnect(Component.literal("[노가다 봇] " + josa(name(boss), "을", "를") + " 못 떼어내서 서버에서 나왔어요"));
				return true;
			}
			if (flee(24)) return busy(name(boss) + "한테서 도망 중", true);
		}

		if (bot.task().holdsGround() && hp > LOW) {
			stopMoving();
			return null;
		}

		if (Config.creeper) {
			Threat c = nearest(Kind.CREEPER, fleeing ? 10 : 7);
			if (c != null) {
				creeperTime++;
				boolean swelling = c.mob instanceof Creeper cr && (cr.getSwellDir() > 0 || cr.isIgnited());
				if (swelling && c.dist < 5 && bot.inv.hasShield() && (cornered > 0 || creeperTime > 160)) {
					raiseShield(c.mob);
					return busy("크리퍼 폭발 막는 중", true);
				}
				// 8초 넘게 따라오면 못 떼어낸 것: 부풀지 않을 때 때려서 밀어냄
				boolean stuckWithIt = creeperTime > 160 && Config.fight;
				if ((!stuckWithIt || swelling) && flee(11)) return busy("크리퍼 피하는 중", true);
				if (Config.fight) return fight(c, "크리퍼 밀어내는 중");
			}
		}

		int crowd = 0;
		for (Threat t : threats) if (t.dist < 9) crowd++;
		if (Config.flee && (crowd >= MANY || crowdRunning && threats.size() >= MANY && near.dist < 22)) {
			if (!crowdRunning) {
				crowdRunning = true;
				crowdTime = 0;
				if (++crowdRuns == 3 && Config.fleeHome && !(bot.task() instanceof GoTask)) {
					bot.task().leave("몬스터가 계속 몰려와요");
				}
			}
			// 계속 못 떼어내면 싸우는 수밖에 없음
			if (++crowdTime < 400 && crowdRuns < 5 && flee(30)) return busy("몬스터가 많아서 도망 중", true);
		} else {
			crowdRunning = false;
		}

		if (hp <= LOW && near.dist < 12) {
			if (Config.seal && near.dist > 3 && canSeal()) return startSeal();
			if (Config.flee && flee(16)) return busy("피가 적어서 도망 중", true);
		}

		Threat r = nearest(Kind.RANGED, 16);
		if (r != null && (r.dist > 3.5 || near == r)) {
			Boolean did = ranged(r, near);
			if (did != null) return did;
		}

		Threat m = nearest(Kind.MELEE, 7);
		if (m != null && Config.fight) return fight(m, with(name(m)) + " 싸우는 중");
		if (m != null && Config.flee && flee(14)) return busy(name(m) + "한테서 도망 중", true);
		if (fleeing && near.dist < 12 && walker.active()) {
			walker.tick();
			return busy("도망 중", true);
		}
		stopMoving();
		return null;
	}

	private Boolean ranged(Threat r, Threat near) {
		LocalPlayer p = bot.player();
		if (r.dist < 4 && Config.fight) return fight(r, with(name(r)) + " 싸우는 중");
		// 마녀는 활 쏘는 몬스터와 달리 공격 중인지 표시가 없고, 물약은 방패로 못 막음
		boolean witch = r.mob.getType().toString().contains("witch");
		boolean drawing = r.mob.isUsingItem() || r.mob.isAggressive() || witch;
		if (witch && Config.fight && r.dist < 12) return fight(r, with(name(r)) + " 싸우는 중");
		if (bot.inv.hasShield()) {
			// 활을 당기면 막고, 아니면 다가가서 싸움
			if (r.mob.isUsingItem() && r.mob.getTicksUsingItem() > 6 || p.isBlocking() && blockTimer > 0) {
				if (r.mob.isUsingItem()) blockTimer = 6;
				else blockTimer--;
				raiseShield(r.mob);
				return busy("화살 막는 중", true);
			}
			if (Config.fight && drawing && r.dist < 12) return fight(r, name(r) + "한테 다가가는 중");
			return null;
		}
		if (!drawing && r.dist > 12) return null;
		if (hiding) {
			Walker.State s = walker.tick();
			hideTimer++;
			if (s == Walker.State.DONE && !p.hasLineOfSight(r.mob)) {
				if (hideTimer > 160) {
					hiding = false;
					noHide = 200;
				}
				return busy("벽 뒤에 숨는 중", true);
			}
			if (walker.active() && hideTimer < 120) return busy("벽 뒤로 숨으러 가는 중", true);
			hiding = false;
			noHide = 100;
		}
		if (noHide == 0) {
			hiding = true;
			fleeing = false;
			chasing = false;
			hideTimer = 0;
			List<Vec3> eyes = new ArrayList<>();
			for (Threat t : threats) if (t.kind == Kind.RANGED) eyes.add(t.mob.getEyePosition());
			walker.go(new Goal() {
				@Override
				public boolean done(int x, int y, int z) {
					for (Vec3 e : eyes) {
						if (Sight.clear(bot.grid, e.x, e.y, e.z, x + 0.5, y + 1.5, z + 0.5)) return false;
						if (Sight.clear(bot.grid, e.x, e.y, e.z, x + 0.5, y + 0.5, z + 0.5)) return false;
					}
					return true;
				}

				@Override
				public double left(int x, int y, int z) {
					return 0;
				}
			}, bot.grid, false, 3, 700, awayFromThreats());
			walker.tick();
			return busy("벽 뒤로 숨으러 가는 중", true);
		}
		// 숨을 곳이 없으면 등 보이고 도망가는 것보다 다가가서 잡는 게 안전함
		if (Config.fight) return fight(r, name(r) + "한테 다가가는 중");
		if (Config.flee && flee(18)) return busy(name(r) + "한테서 도망 중", true);
		return null;
	}

	/** 받침이 있으면 앞의 것, 없으면 뒤의 것을 붙임 */
	private static String josa(String n, String closed, String open) {
		char c = n.charAt(n.length() - 1);
		return n + (c >= '가' && c <= '힣' && (c - '가') % 28 != 0 ? closed : open);
	}

	private static String with(String n) {
		return josa(n, "과", "와");
	}

	private static String name(Threat t) {
		return t.mob.getType().getDescription().getString();
	}

	private void raiseShield(Entity at) {
		bot.look.at(at.getEyePosition());
		bot.hands.use(InteractionHand.OFF_HAND);
	}

	private PathSearch.Cost awayFromThreats() {
		List<Vec3> at = new ArrayList<>();
		for (Threat t : threats) at.add(t.mob.position());
		return (x, y, z) -> {
			double c = 0;
			for (Vec3 v : at) {
				double d = Math.sqrt((v.x - x - 0.5) * (v.x - x - 0.5) + (v.y - y) * (v.y - y) + (v.z - z - 0.5) * (v.z - z - 0.5));
				if (d < 7) c += (7 - d) * 1.5;
			}
			return c;
		};
	}

	/** 모든 몬스터한테서 far칸 이상 떨어질 때까지 뜀. 갈 곳이 없으면 false */
	private boolean flee(double far) {
		if (hiding) {
			hiding = false;
			walker.stop();
		}
		if (cornered > 0) {
			cornered--;
			return false;
		}
		if (!fleeing || !walker.active() || ++fleeTimer > 25) {
			fleeing = true;
			chasing = false;
			fleeTimer = 0;
			List<Vec3> at = new ArrayList<>();
			for (Threat t : threats) at.add(t.mob.position());
			P here = bot.here();
			walker.go(new Goal() {
				@Override
				public boolean done(int x, int y, int z) {
					return left(x, y, z) <= 0;
				}

				@Override
				public double left(int x, int y, int z) {
					double min = 99;
					for (Vec3 v : at) min = Math.min(min, Math.hypot(v.x - x - 0.5, v.z - z - 0.5) + Math.abs(v.y - y) * 0.5);
					return Math.max(0, far - min);
				}
			}, bot.grid, false, 3, 2500, awayFromThreats());
			walker.fast();
			if (walker.state() == Walker.State.FAIL || walker.state() == Walker.State.DONE && !far(here, at, 5)) {
				fleeing = false;
				cornered = 30;
				return false;
			}
		}
		Walker.State s = walker.tick();
		if (s == Walker.State.FAIL) {
			fleeing = false;
			cornered = 30;
			return false;
		}
		return true;
	}

	private static boolean far(P here, List<Vec3> at, double d) {
		for (Vec3 v : at) if (Math.hypot(v.x - here.x() - 0.5, v.z - here.z() - 0.5) < d) return false;
		return true;
	}

	private boolean fight(Threat t, String what) {
		LocalPlayer p = bot.player();
		if (fleeing || hiding) {
			walker.stop();
			fleeing = false;
			hiding = false;
		}
		int w = bot.inv.weapon(t.mob);
		if (w >= 0) bot.inv.hold(w);
		Vec3 mob = t.mob.position();
		double h = t.mob.getBoundingBox().maxY - t.mob.getBoundingBox().minY;
		Vec3 seen = bot.hands.hittable(t.mob);
		bot.look.at(seen != null ? seen : mob.add(0, Math.min(h * 0.7, 1.5), 0));
		bot.hands.attack(t.mob);
		// 거리 조절: 앞이 안전할 때만 다가가고, 너무 붙으면 물러남
		double flat = Math.hypot(mob.x - p.getX(), mob.z - p.getZ());
		boolean straight = !p.horizontalCollision && Math.abs(mob.y - p.getY()) < 1.5 && safeToward(mob.x - p.getX(), mob.z - p.getZ());
		// 바로 옆이라도 벽이나 모서리에 막혀서 못 때리면 때릴 수 있는 자리로 옮김
		if (t.dist < 18 && (flat > 2.6 ? chasing && walker.active() || !straight : seen == null)) {
			chase(t);
			return busy(what, true);
		}
		if (chasing) {
			chasing = false;
			walker.stop();
		}
		if (flat > 2.6 && t.dist < 18) {
			bot.input.forward = true;
		} else if (flat < 1.6 && safeToward(p.getX() - mob.x, p.getZ() - mob.z)) {
			bot.input.back = true;
		}
		return busy(what, true);
	}

	/** 곧장 못 가면 길을 찾아서 다가감. 갈 길이 없으면 당분간 무시 */
	private void chase(Threat t) {
		if (!chasing || !walker.active() || ++chaseTimer > 25) {
			chasing = true;
			chaseTimer = 0;
			Vec3 m = t.mob.position();
			double middle = (t.mob.getBoundingBox().minY + t.mob.getBoundingBox().maxY) / 2;
			walker.go(Goal.strike(bot.grid, m.x, middle, m.z), bot.grid, false, 3, 1500, null);
			walker.fast();
		}
		if (walker.tick() == Walker.State.FAIL) {
			chasing = false;
			ignore(t);
			startPlug(t);
		}
	}

	// ───────── 못 닿는 몬스터 쪽 구멍 막기 ─────────

	private P plugAt;
	private Mob plugFor;
	private int plugTimer;
	private int plugCount;
	/** 몬스터마다 두 번까지만 */
	private final Map<Integer, Integer> plugged = new HashMap<>();

	/** 굴에서 못 닿는 몬스터가 이쪽을 보고 있으면, 그 사이 구멍을 돌로 막음 */
	private void startPlug(Threat t) {
		if (!Config.seal || t.dist > 16 || !bot.player().onGround() || bot.inv.count(Inv::isFiller) < 4) return;
		// 머리 위가 막힌 굴 안에서만
		if ((bot.grid.at(bot.here().add(0, 2, 0)) & Grid.OPEN) != 0) return;
		if (plugged.merge(t.mob.getId(), 1, Integer::sum) > 2) return;
		P at = plugCell(t.mob);
		if (at == null) return;
		plugAt = at;
		plugFor = t.mob;
		plugTimer = plugCount = 0;
	}

	/** 몬스터가 보이는 쪽으로 처음 나오는 빈칸. 가려져 있으면 null */
	private P plugCell(Mob mob) {
		Vec3 eye = bot.player().getEyePosition();
		P h = bot.here();
		var box = mob.getBoundingBox();
		for (double k : new double[] {0.85, 0.5, 0.15}) {
			Vec3 to = new Vec3(box.getCenter().x, box.minY + (box.maxY - box.minY) * k, box.getCenter().z);
			if (!bot.hands.clear(to)) continue;
			Vec3 step = to.subtract(eye).normalize().scale(0.1);
			Vec3 at = eye;
			for (int i = 0; i < 36; i++) {
				at = at.add(step);
				P c = new P((int) Math.floor(at.x), (int) Math.floor(at.y), (int) Math.floor(at.z));
				if (c.x() == h.x() && c.z() == h.z() && c.y() >= h.y() && c.y() <= h.y() + 1) continue;
				if ((bot.grid.at(c) & Grid.OPEN) == 0) break;
				if (support(c) != null) return c;
			}
		}
		return null;
	}

	/** 그 칸에 놓을 때 우클릭할 옆 블록의 방향 */
	private Direction support(P c) {
		for (Direction d : Direction.values()) {
			P n = c.add(d.getStepX(), d.getStepY(), d.getStepZ());
			if ((bot.grid.at(n) & Grid.FLOOR) == 0) continue;
			Vec3 face = new Vec3(c.x() + 0.5 + d.getStepX() * 0.48, c.y() + 0.5 + d.getStepY() * 0.48, c.z() + 0.5 + d.getStepZ() * 0.48);
			if (bot.hands.clear(face)) return d;
		}
		return null;
	}

	private boolean plugUp() {
		if (plugFor.isAlive() && (bot.grid.at(plugAt) & Grid.OPEN) == 0) {
			bot.grid.placed(plugAt);
			plugAt = ++plugCount < 5 ? plugCell(plugFor) : null;
		}
		int s = bot.inv.find(Inv::isFiller);
		if (plugAt == null || !plugFor.isAlive() || s < 0 || ++plugTimer > 80) {
			plugAt = null;
			return true;
		}
		if (!bot.inv.hold(s)) return busy("구멍 막는 중", true);
		Direction d = support(plugAt);
		if (d == null) {
			plugAt = null;
			return true;
		}
		Vec3 face = new Vec3(plugAt.x() + 0.5 + d.getStepX() * 0.5, plugAt.y() + 0.5 + d.getStepY() * 0.5, plugAt.z() + 0.5 + d.getStepZ() * 0.5);
		bot.hands.click(plugAt.add(d.getStepX(), d.getStepY(), d.getStepZ()), face, d.getOpposite());
		return busy("구멍 막는 중", true);
	}

	/** 그 방향으로 한 걸음이 안전한지 (낭떠러지, 용암 아님) */
	private boolean safeToward(double dx, double dz) {
		double len = Math.hypot(dx, dz);
		if (len < 0.01) return false;
		LocalPlayer p = bot.player();
		int y = bot.here().y();
		for (double k : new double[] {0.6, 1.2}) {
			int x = (int) Math.floor(p.getX() + dx / len * k);
			int z = (int) Math.floor(p.getZ() + dz / len * k);
			if (bot.grid.stand(x, y, z) || bot.grid.stand(x, y + 1, z) || bot.grid.open(x, y, z) && bot.grid.stand(x, y - 1, z)) continue;
			return false;
		}
		return true;
	}

	// ───────── 굴 막기 ─────────

	private List<P> openings() {
		P h = bot.here();
		List<P> out = new ArrayList<>();
		for (int y = 0; y <= 1; y++) {
			for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
				P c = h.add(d[0], y, d[1]);
				if ((bot.grid.at(c) & Grid.OPEN) != 0) out.add(c);
			}
		}
		return out;
	}

	/** 머리 위가 막힌 굴 안이고, 막을 블록이 충분할 때만 */
	private boolean canSeal() {
		if (sealFails >= 2 || !bot.player().onGround()) return false;
		P h = bot.here();
		if ((bot.grid.at(h.add(0, 2, 0)) & Grid.OPEN) != 0) return false;
		List<P> open = openings();
		if (open.isEmpty() || open.size() > 6) return false;
		for (P c : open) if (c.y() == h.y() && (bot.grid.at(c.add(0, -1, 0)) & Grid.OPEN) != 0) return false;
		return bot.inv.count(Inv::isFiller) >= open.size();
	}

	private boolean startSeal() {
		stopMoving();
		sealing = true;
		sealTimer = 0;
		return busy("굴 입구 막는 중", true);
	}

	private boolean sealUp(float hp) {
		LocalPlayer p = bot.player();
		List<P> open = openings();
		if (open.isEmpty()) {
			sealing = false;
			healTimer = 0;
			return busy("막힌 굴에서 회복 중", false);
		}
		if (++sealTimer > 100) {
			sealing = false;
			sealFails++;
			unsealing = true;
			return true;
		}
		int s = bot.inv.find(Inv::isFiller);
		if (s < 0) {
			sealing = false;
			sealFails++;
			return true;
		}
		// 칸 가운데로
		P h = bot.here();
		if (Math.hypot(h.x() + 0.5 - p.getX(), h.z() + 0.5 - p.getZ()) > 0.2 && sealTimer < 25) {
			if (bot.look.walkTo(h.x() + 0.5, h.z() + 0.5) < 40) {
				bot.input.forward = true;
				bot.input.sneak = true;
			}
			return busy("굴 입구 막는 중", true);
		}
		if (!bot.inv.hold(s)) return busy("굴 입구 막는 중", true);
		P c = open.get(0);
		// 바닥(또는 방금 놓은 블록) 윗면을 우클릭해서 놓음
		Vec3 top = new Vec3(c.x() + 0.5, c.y(), c.z() + 0.5);
		if (bot.hands.click(c.add(0, -1, 0), top, Direction.UP) && !sealed.contains(c)) {
			sealed.add(c);
			bot.grid.placed(c);
		}
		return busy("굴 입구 막는 중", true);
	}

	private boolean inside(float hp) {
		LocalPlayer p = bot.player();
		sealed.removeIf(c -> (bot.grid.at(c) & Grid.OPEN) != 0);
		if (sealed.isEmpty()) {
			unsealing = false;
			return true;
		}
		if (!unsealing) {
			healTimer++;
			boolean ready = hp >= Math.min(HEALED, p.getMaxHealth()) || healTimer > 1200;
			if (!ready) {
				if (eat(true)) return busy("막힌 굴에서 먹는 중", false);
				// 회복이 안 되면 집으로
				if (healTimer > 400 && p.getFoodData().getFoodLevel() < 18 && bot.inv.food(true) < 0) {
					unsealing = true;
					if (Config.fleeHome) bot.task().leave("먹을 게 없어서 회복을 못 해요");
				}
				return busy("막힌 굴에서 회복 중 (" + Math.round(hp) + "/" + Math.round(p.getMaxHealth()) + ")", false);
			}
			unsealing = true;
		}
		P c = sealed.get(sealed.size() - 1);
		switch (bot.hands.dig(c)) {
			case DONE, FAIL, NO_TOOL -> sealed.remove(c);
			default -> { }
		}
		if (sealed.isEmpty()) {
			unsealing = false;
			sealFails = 0;
		}
		return busy("막은 곳 다시 뚫는 중", false);
	}

	// ───────── 먹기와 회복 ─────────

	private boolean eat(boolean emergency) {
		if (!Config.eat) return false;
		LocalPlayer p = bot.player();
		int food = bot.inv.food(emergency && p.getHealth() <= LOW);
		if (food < 0) {
			eating = false;
			return false;
		}
		if (!bot.inv.hold(food)) return true;
		if (!eating) {
			eating = true;
			eatTimer = 0;
		}
		if (++eatTimer > 80) {
			eating = false;
			return false;
		}
		bot.hands.use(InteractionHand.MAIN_HAND);
		return true;
	}

	/** 말을 타고 있을 때. 말이 몬스터보다 빨라서 싸우지 않고 계속 달리고, 먹기와 토템, 최후의 수단만 */
	boolean riding() {
		clock++;
		LocalPlayer p = bot.player();
		scan();
		float hp = p.getHealth() + p.getAbsorptionAmount();
		Threat near = threats.isEmpty() ? null : threats.get(0);
		calm = near == null ? calm + 1 : 0;
		danger = near != null && near.dist < 12;
		if (lastResort(hp, near)) return true;
		offhand(hp);
		if (eating && p.isUsingItem()) {
			bot.hands.use(InteractionHand.MAIN_HAND);
			return false;
		}
		eating = false;
		int level = p.getFoodData().getFoodLevel();
		if (level <= 14 || p.getHealth() < p.getMaxHealth() - 3 && level < 20) eat(p.getHealth() <= LOW);
		return false;
	}

	/** 근처에 몬스터가 있는지 */
	boolean threatened() {
		return !threats.isEmpty();
	}

	private boolean recover(float hp, Threat near) {
		LocalPlayer p = bot.player();
		if (Config.armor && clock % 40 == 1 && calm > 20) bot.inv.wearArmor();
		if (near != null && near.dist < 14 && !(bot.task().holdsGround() && (eating || p.getFoodData().getFoodLevel() <= 14))) return false;
		int level = p.getFoodData().getFoodLevel();
		if (eating && p.isUsingItem()) {
			bot.hands.use(InteractionHand.MAIN_HAND);
			return busy("먹는 중", false);
		}
		eating = false;
		boolean hungry = level <= 14 || p.getHealth() < p.getMaxHealth() - 3 && level < 20;
		if (hungry && (calm > 20 || bot.task().holdsGround()) && p.onGround() && eat(p.getHealth() <= LOW)) return busy("먹는 중", false);
		// 피가 적으면 안전할 때 회복부터
		if (hp <= 10 || resting > 0 && hp < HEALED) {
			if (Config.seal && calm > 5 && canSeal()) return startSeal();
			resting++;
			if (level < 18 && bot.inv.food(true) < 0) {
				// 먹을 게 없어서 회복이 안 됨
				if (Config.fleeHome && !saidRest) {
					saidRest = true;
					bot.task().leave("피가 적은데 먹을 게 없어요");
				}
				return false;
			}
			if (resting < 1200) return busy("회복 중 (" + Math.round(hp) + "/" + Math.round(p.getMaxHealth()) + ")", false);
		}
		resting = 0;
		saidRest = saidRest && hp < HEALED;
		return false;
	}
}
