// Lista as funções que referenciam strings que contêm o texto dado e as decompila.
// Uso: -postScript RefsToString.java "/%spanel_config.ini" "vendor/etc/tvconfig/panel_config/"
import ghidra.app.script.GhidraScript;
import ghidra.app.decompiler.DecompInterface;
import ghidra.program.model.listing.*;
import ghidra.program.model.address.*;
import ghidra.program.model.symbol.*;
import java.util.*;

public class RefsToString extends GhidraScript {
    @Override
    public void run() throws Exception {
        DecompInterface di = new DecompInterface();
        di.openProgram(currentProgram);
        Set<Function> done = new LinkedHashSet<>();
        for (String want : getScriptArgs()) {
            DataIterator it = currentProgram.getListing().getDefinedData(true);
            while (it.hasNext()) {
                Data d = it.next();
                Object v = d.getValue();
                if (!(v instanceof String) || !((String) v).contains(want)) continue;
                println("== string '" + v + "' @ " + d.getAddress());
                for (Reference r : getReferencesTo(d.getAddress())) {
                    Function f = getFunctionContaining(r.getFromAddress());
                    println("   ref de " + r.getFromAddress() + " em " + (f == null ? "?" : f.getName() + " @ " + f.getEntryPoint()));
                    if (f != null) done.add(f);
                }
            }
        }
        for (Function f : done) {
            println("---- " + f.getName() + " @ " + f.getEntryPoint());
            var r = di.decompileFunction(f, 120, monitor);
            println(r.decompileCompleted() ? r.getDecompiledFunction().getC() : "FALHOU");
        }
    }
}
