package com.javadeeplab.javacore.passbyvalue.service.impl;

import java.util.List;

import org.springframework.stereotype.Service;

import com.javadeeplab.javacore.passbyvalue.dto.PassByValueResult;
import com.javadeeplab.javacore.passbyvalue.dto.PassByValueResult.VariableView;
import com.javadeeplab.javacore.passbyvalue.model.Box;
import com.javadeeplab.javacore.passbyvalue.model.Experiment;
import com.javadeeplab.javacore.passbyvalue.service.PassByValueService;
import com.javadeeplab.trace.service.TraceRecorder;

/** Runs one experiment: the caller holds {@code a} (and {@code b}), calls a method, then looks at its variables. */
@Service
public class PassByValueServiceImpl implements PassByValueService {

    private final TraceRecorder recorder;

    public PassByValueServiceImpl(TraceRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public PassByValueResult run(Experiment experiment) {
        MemoryProbe probe = new MemoryProbe(recorder);
        Box a = new Box("Ada");
        Box b = new Box("Linus");
        probe.callerVariable("a", a);
        if (experiment == Experiment.SWAP || experiment == Experiment.RETURN_NEW) {
            probe.callerVariable("b", b);
        }
        List<VariableView> before = probe.callerView();
        probe.caller("jc01.caller.before.title", "jc01.caller.before");

        switch (experiment) {
            case SWAP -> PassByValueExamples.swap(a, b, probe);
            case MUTATE -> PassByValueExamples.rename(a, "Grace", probe);
            case REASSIGN -> PassByValueExamples.replace(a, "Grace", probe);
            case RETURN_NEW -> {
                Box[] swapped = PassByValueExamples.swapped(a, b, probe);
                a = swapped[0];
                b = swapped[1];
                probe.callerVariable("a", a);
                probe.callerVariable("b", b);
            }
        }

        List<VariableView> after = probe.callerView();
        probe.caller("jc01.caller.after.title", "jc01.caller.after." + experiment.slug());
        return new PassByValueResult(experiment.slug(), before, after, changed(before, after));
    }

    private static boolean changed(List<VariableView> before, List<VariableView> after) {
        for (int i = 0; i < before.size(); i++) {
            if (!before.get(i).value().equals(after.get(i).value())) {
                return true;
            }
        }
        return false;
    }
}
