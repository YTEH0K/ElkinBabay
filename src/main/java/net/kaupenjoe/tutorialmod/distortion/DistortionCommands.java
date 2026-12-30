package net.kaupenjoe.tutorialmod.distortion;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.kaupenjoe.tutorialmod.distortion.network.DistortionNetwork;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

public final class DistortionCommands {
    private static final SimpleCommandExceptionType INVALID_PRECISION =
            new SimpleCommandExceptionType(Component.translatable("command.tutorialmod.distortion.precision"));

    private DistortionCommands() {
    }

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("rift")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("distortion")
                        .then(Commands.literal("set")
                                .then(Commands.argument("value", DoubleArgumentType.doubleArg(0, 100))
                                        .executes(ctx -> change(ctx.getSource(), tenths(ctx), false))))
                        .then(Commands.literal("add")
                                .then(Commands.argument("value", DoubleArgumentType.doubleArg(0, 100))
                                        .executes(ctx -> change(ctx.getSource(), tenths(ctx), true))))
                        .then(Commands.literal("reset")
                                .executes(ctx -> change(ctx.getSource(), 0, false)))));
    }

    private static int tenths(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        double value = DoubleArgumentType.getDouble(context, "value");
        int tenths = (int) Math.round(value * 10);
        if (value != tenths / 10.0D) {
            throw INVALID_PRECISION.create();
        }
        return tenths;
    }

    private static int change(CommandSourceStack source, int value, boolean add) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        DistortionData data = player.getData(ModAttachments.DISTORTION.get());
        int previous = data.getDistortionTenths();
        boolean countdown = data.hasDeathCountdown();
        if (add) {
            data.addTenths(value);
        } else {
            data.setTenths(value);
        }

        int current = data.getDistortionTenths();
        if (current < previous && previous >= 800) {
            DistortionEffectManager.clearExpiredEffects(player, current, countdown);
        }
        DistortionEffectManager.refreshAttributeModifiers(player, data);
        DistortionNetwork.sync(player, current);

        String display = current % 10 == 0 ? Integer.toString(current / 10) : Double.toString(current / 10.0D);
        String key = current == 1000 ? "command.tutorialmod.distortion.maximum" : "command.tutorialmod.distortion.level";
        source.sendSuccess(() -> Component.translatable(key, display), false);
        return 1;
    }
}
