package com.hbmzz.zzconsole;

import com.hbmzz.zzcorenext.config.ConfigLoaders;
import com.hbmzz.zzcorenext.config.ConfigSource;
import com.hbmzz.zzcorenext.controlroom.ControlRoom;
import com.hbmzz.zzcorenext.event.EmitTiming;
import com.hbmzz.zzcorenext.event.EventBus;
import com.hbmzz.zzcorenext.kernel.KernelBridge;
import com.hbmzz.zzcorenext.opening.OpeningSequence;
import com.hbmzz.zzcorenext.power.BackupPowerController;
import com.hbmzz.zzcorenext.session.GameSession;
import com.hbmzz.zzcorenext.session.ScramTimingException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;

/**
 * ZzConsoleMain — zzcore-next 的控制台前端（总监 2026-12-25 指令：写个 exe 玩玩）。
 *
 * <p>接线口径与 HBMZZ-ZZ / ZZ-NEXT 同构：普通类路径 jar，同 JVM 直接 API。
 * 区别是没有 Minecraft——内核用 {@link HeadlessKernel}（演示占位，数值不是裁定），
 * 钟由控制台主循环推（SINGLE DRIVER 规则不变：一次 tick = 钟走一遍 + kernel.step 恰好一次）。
 *
 * <p>未裁定项的立场与冻结线一致：scram 时序 UNDECIDED 时拒绝执行，但玩家可以用
 * 命令显式选一个演示时序（那是玩家的选择，不是总监的裁定，界面上写明白）。
 * 开场 skip 策略 UNDECIDED 同理：skip 会响亮地失败，不替谁做决定。
 */
public final class ZzConsoleMain {

    /** 每 tick 推的会话秒数——沿用 1.12.2 线的占位口径（总监指令：tick 间隔不动）。 */
    private static final double TICK_SECONDS = 0.05;

    /** 内置演示配置：节点/负荷/开场脚本都是数据，走 ConfigSource 正路，不硬编码布局。 */
    private static final String DEFAULT_CONFIG = ""
            + "# ZZCONSOLE 演示配置（数据归配置，不硬编码）\n"
            + "control.room.nodes = 主控台, DFC-A, DFC-B, 堆芯监控, 备电盘, 广播室\n"
            + "power.load.priority = 冷却主泵, 仪控, 照明, 通风机, 生活用电\n"
            + "opening.script = EXPLOSION_SFX, COVERUP_MESSAGE, DFC_FORCED_START\n";

    private final GameSession session;
    private final EventBus bus;
    private final ControlRoom controlRoom;
    private final BackupPowerController backupPower;
    private final OpeningSequence opening;
    private final HeadlessKernel kernel;

    private ZzConsoleMain(ConfigSource config) {
        kernel = new HeadlessKernel();
        bus = new EventBus();
        session = new GameSession(kernel);
        controlRoom = ConfigLoaders.controlRoom(config);
        backupPower = ConfigLoaders.backupPower(session, config);
        opening = ConfigLoaders.opening(session, config);
        session.setEventBus(bus);
        // 所有已知事件都接上监听器，总线一响控制台就有动静
        for (String name : com.hbmzz.zzcorenext.event.SessionEvents.ALL) {
            bus.subscribe(name, new Printer());
        }
    }

    // ------------------------------------------------------------------ main

    public static void main(String[] args) throws IOException {
        ConfigSource config;
        if (args.length > 0) {
            byte[] bytes = Files.readAllBytes(Path.of(args[0]));
            config = ConfigSource.parseBytes(bytes);
            System.out.println("[zzconsole] 配置载入: " + args[0]);
        } else {
            config = ConfigSource.parse(DEFAULT_CONFIG);
            System.out.println("[zzconsole] 使用内置演示配置（把配置文件路径当参数传入可换）");
        }

        ZzConsoleMain app = new ZzConsoleMain(config);
        app.banner();

        try (Scanner in = new Scanner(System.in, StandardCharsets.UTF_8)) {
            while (true) {
                System.out.print("zz> ");
                if (!in.hasNextLine()) {
                    break;
                }
                String line = in.nextLine().trim();
                if (line.isEmpty()) {
                    continue;
                }
                if (!app.dispatch(line)) {
                    break;
                }
            }
        }
        System.out.println("[zzconsole] 会话结束。总线共派发 " + app.bus.dispatchedCount() + " 个事件。");
    }

    private void banner() {
        System.out.println("================================================");
        System.out.println("  ZZCONSOLE — zzcore-next 控制台（冻结线 4ee7e67 移植版）");
        System.out.println("  控制室节点 " + controlRoom.nodeCount() + " 个: "
                + String.join(", ", controlRoom.nodeNames()));
        System.out.println("  输入 help 看命令。tick 间隔固定 " + TICK_SECONDS + "s/次。");
        System.out.println("================================================");
    }

    /** 命令分发。返回 false = 退出。 */
    private boolean dispatch(String line) {
        String[] parts = line.split("\\s+");
        String cmd = parts[0].toLowerCase(Locale.ROOT);
        try {
            switch (cmd) {
                case "help":
                    help();
                    break;
                case "status":
                    status();
                    break;
                case "tick": {
                    int n = parts.length > 1 ? Integer.parseInt(parts[1]) : 1;
                    if (n < 1 || n > 100000) {
                        System.out.println("[zzconsole] tick 次数范围 1..100000");
                        break;
                    }
                    for (int i = 0; i < n; i++) {
                        session.tick(TICK_SECONDS);
                    }
                    System.out.printf("[zzconsole] %d tick -> 世界时间 %.2fs  功率 %.1f MW%n",
                            n, session.worldSeconds(), session.reactorPowerMw());
                    break;
                }
                case "mainpump":
                    pump(parts, true);
                    break;
                case "auxpump":
                    pump(parts, false);
                    break;
                case "dfc":
                    dfc(parts);
                    break;
                case "grid":
                    grid(parts);
                    break;
                case "opening":
                    openingCmd(parts);
                    break;
                case "scramtiming":
                    scramTiming(parts);
                    break;
                case "scram":
                    scram();
                    break;
                case "quit":
                case "exit":
                    return false;
                default:
                    System.out.println("[zzconsole] 未知命令: " + cmd + "（help 看列表）");
            }
        } catch (ScramTimingException e) {
            System.out.println("[zzconsole] scram 拒绝执行: " + e.getMessage());
        } catch (IllegalStateException e) {
            System.out.println("[zzconsole] 拒绝执行: " + e.getMessage());
        } catch (NumberFormatException e) {
            System.out.println("[zzconsole] 数字参数不对: " + e.getMessage());
        }
        return true;
    }

    // ------------------------------------------------------------- commands

    private void help() {
        System.out.println("  tick [n]              推进 n 次会话 tick（默认 1，每次 " + TICK_SECONDS + "s）");
        System.out.println("  status                当前状态面板");
        System.out.println("  mainpump on|off       主泵启停");
        System.out.println("  auxpump on|off        辅助泵启停");
        System.out.println("  dfc force             指令强启 DFC（IDLE -> FORCED）");
        System.out.println("  dfc run               接管操作（FORCED -> RUNNING）");
        System.out.println("  grid loss             电网失电（走备电控制器的甩负荷流程）");
        System.out.println("  grid restore          电网恢复（LIFO 回电）");
        System.out.println("  opening next          开场序列放一拍");
        System.out.println("  opening skip          开场跳过（策略 UNDECIDED 时会响亮拒绝）");
        System.out.println("  opening status        开场进度");
        System.out.println("  scramtiming before|after   显式选 scram 事件时序（演示用，非总监裁定）");
        System.out.println("  scram                 紧急停堆（时序未选时拒绝执行）");
        System.out.println("  quit                  退出");
    }

    private void status() {
        System.out.println("---- 状态 ----");
        System.out.printf("世界时间   %.2fs%n", session.worldSeconds());
        System.out.printf("反应堆功率 %.1f MW%n", session.reactorPowerMw());
        System.out.printf("DFC        %s%n", session.dfcPhase());
        System.out.printf("电源       %s（上次切换 %.2fs）%n",
                session.powerState(), session.lastPowerTransitionAt());
        System.out.printf("主泵       %s   辅泵 %s%n",
                session.mainPumpRunning() ? "运转" : "停",
                session.auxPumpRunning() ? "运转" : "停");
        System.out.printf("scram时序  %s%n", session.scramEmitTiming());
        System.out.printf("开场       %s（已放 %d/%d 拍）%n",
                opening.finished() ? "放完" : (opening.skipped() ? "已跳过" : "进行中"),
                opening.playedEvents().size(), opening.script().size());
        if (!backupPower.shedLog().isEmpty()) {
            System.out.println("甩负荷中   " + String.join(", ", backupPower.shedLog()));
        }
    }

    private void pump(String[] parts, boolean main) {
        if (parts.length < 2) {
            System.out.println("[zzconsole] 用法: " + (main ? "mainpump" : "auxpump") + " on|off");
            return;
        }
        boolean on = parts[1].equalsIgnoreCase("on");
        if (main) {
            session.setMainPump(on);
        } else {
            session.setAuxPump(on);
        }
    }

    private void dfc(String[] parts) {
        String sub = parts.length > 1 ? parts[1].toLowerCase(Locale.ROOT) : "";
        if (sub.equals("force")) {
            session.forceStartDfc();
        } else if (sub.equals("run")) {
            if (!session.beginRunning()) {
                System.out.println("[zzconsole] 当前阶段 " + session.dfcPhase()
                        + "，接管无意义（只有 FORCED 能转 RUNNING）");
            }
        } else {
            System.out.println("[zzconsole] 用法: dfc force | dfc run");
        }
    }

    private void grid(String[] parts) {
        String sub = parts.length > 1 ? parts[1].toLowerCase(Locale.ROOT) : "";
        if (sub.equals("loss")) {
            backupPower.onGridLoss();
        } else if (sub.equals("restore")) {
            backupPower.onGridRestored();
        } else {
            System.out.println("[zzconsole] 用法: grid loss | grid restore");
        }
    }

    private void openingCmd(String[] parts) {
        String sub = parts.length > 1 ? parts[1].toLowerCase(Locale.ROOT) : "";
        if (sub.equals("next")) {
            if (opening.next()) {
                System.out.println("[zzconsole] 开场放拍，剩余 "
                        + (opening.script().size() - opening.playedEvents().size()) + " 拍");
            } else {
                System.out.println("[zzconsole] 开场已结束（放完或跳过），没有下一拍");
            }
        } else if (sub.equals("skip")) {
            opening.skip(); // UNDECIDED 时响亮失败，交给外层 catch
        } else if (sub.equals("status")) {
            System.out.println("开场脚本: " + opening.script());
            System.out.println("已放: " + opening.playedEvents()
                    + "  完成=" + opening.finished() + "  跳过=" + opening.skipped()
                    + "  跳过策略=" + opening.skipPolicy());
        } else {
            System.out.println("[zzconsole] 用法: opening next|skip|status");
        }
    }

    private void scramTiming(String[] parts) {
        if (parts.length < 2) {
            System.out.println("[zzconsole] 当前时序: " + session.scramEmitTiming()
                    + "（用法: scramtiming before|after；这是玩家演示选择，不是冻结线裁定）");
            return;
        }
        EmitTiming t = switch (parts[1].toLowerCase(Locale.ROOT)) {
            case "before" -> EmitTiming.BEFORE_KERNEL;
            case "after" -> EmitTiming.AFTER_KERNEL;
            case "undecided" -> EmitTiming.UNDECIDED;
            default -> null;
        };
        if (t == null) {
            System.out.println("[zzconsole] 只能选 before | after | undecided");
            return;
        }
        session.setScramEmitTiming(t);
        System.out.println("[zzconsole] scram 时序设为 " + t + "（仅本控制台会话生效，不回填冻结线）");
    }

    private void scram() {
        session.scram(); // UNDECIDED 时抛 ScramTimingException，外层接住大声报
        System.out.println("[zzconsole] 停堆完成，需求已清零。");
    }

    // --------------------------------------------------------------- event IO

    /** 总线监听器：事件一响就打一行，带世界时间戳。 */
    private final class Printer implements EventBus.Listener {
        @Override
        public void onEvent(String name, Map<String, String> payload) {
            String extra = payload == null || payload.isEmpty() ? ""
                    : "  " + payload;
            System.out.printf("  [事件 %7.2fs] %s%s%n", session.worldSeconds(), name, extra);
        }
    }
}