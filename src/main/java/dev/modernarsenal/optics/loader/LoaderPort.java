package dev.modernarsenal.optics.loader;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmBlockEntity;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentSchema;
import com.verr1.synaxis.foundation.cimulink.core.component.ComponentTypeId;
import com.verr1.synaxis.foundation.cimulink.core.signal.PortDef;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalType;
import com.verr1.synaxis.foundation.cimulink.core.signal.SignalValue;
import com.verr1.synaxis.foundation.cimulink.game.endpoint.EndpointId;
import dev.modernarsenal.synaxis.BlockPlantPort;

import java.util.List;

/**
 * A mechanical arm on the Synaxis bus, through a Plant Proxy: {@code round} picks a round by its number (0: Create's
 * own way), {@code hold} stops the loading. Both act when they change: an unwired input writes its default every step.
 */
public final class LoaderPort extends BlockPlantPort<ArmBlockEntity> {

    private static final ComponentTypeId TYPE = ComponentTypeId.of("modernarsenal:plant/loading_arm");
    private static final ComponentSchema SCHEMA = ComponentSchema.of(
            List.of(PortDef.input("round", SignalType.REAL), PortDef.input("hold", SignalType.BOOLEAN)),
            List.of(PortDef.output("chosen", SignalType.REAL), PortDef.output("kinds", SignalType.REAL),
                    PortDef.output("count", SignalType.REAL), PortDef.output("holding", SignalType.BOOLEAN),
                    PortDef.output("state", SignalType.REAL)));

    private static final class Last {
        private int round;
        private boolean hold;
    }

    private final Last last = memory(Last::new);

    public LoaderPort(ArmBlockEntity arm, EndpointId endpointId, String name) {
        super(arm, endpointId, name);
    }

    private List<LoaderArm> arm() {
        return List.of((LoaderArm) blockEntity);
    }

    @Override
    public ComponentTypeId componentType() {
        return TYPE;
    }

    @Override
    public ComponentSchema schema() {
        return SCHEMA;
    }

    @Override
    public void applyInput(String name, SignalValue value) {
        if (name.equals("round")) {
            int round = (int) Math.round(real(value));
            if (round == last.round) return;
            last.round = round;
            List<Loaders.Rounds> rounds = Loaders.rounds(arm());
            if (round <= 0) Loaders.auto(arm());
            else if (round <= rounds.size()) Loaders.load(arm(), rounds.get(round - 1).round(), false, -1);
        } else if (name.equals("hold") && bool(value) != last.hold) {
            last.hold = bool(value);
            Loaders.hold(arm(), last.hold);
        }
    }

    @Override
    public SignalValue readOutput(String name) {
        if (name.equals("holding")) return new SignalValue.Bool(!((LoaderArm) blockEntity).modernarsenal$held().isEmpty());
        if (name.equals("state")) return new SignalValue.Real(Loaders.state((LoaderArm) blockEntity).ordinal());
        List<Loaders.Rounds> rounds = Loaders.rounds(arm());
        int chosen = Loaders.chosen(arm(), rounds);
        return new SignalValue.Real(switch (name) {
            case "chosen" -> chosen;
            case "kinds" -> rounds.size();
            case "count" -> chosen > 0 ? rounds.get(chosen - 1).count() : rounds.stream().mapToInt(Loaders.Rounds::count).sum();
            default -> 0;
        });
    }
}
