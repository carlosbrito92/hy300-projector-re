// Lista chamadores de funções cujo nome contém o texto: -postScript CallersOf.java factoryRecoverDefaultConfig
import ghidra.app.script.GhidraScript;
import ghidra.program.model.listing.*;
import ghidra.program.model.symbol.*;

public class CallersOf extends GhidraScript {
    @Override
    public void run() throws Exception {
        for (String want : getScriptArgs()) {
            FunctionIterator it = currentProgram.getFunctionManager().getFunctions(true);
            while (it.hasNext()) {
                Function f = it.next();
                if (!f.getName().contains(want)) continue;
                println("== " + f.getName() + " @ " + f.getEntryPoint());
                for (Reference r : getReferencesTo(f.getEntryPoint())) {
                    Function c = getFunctionContaining(r.getFromAddress());
                    println("   de " + r.getFromAddress() + " (" + r.getReferenceType() + ") em " + (c == null ? "?" : c.getName()));
                }
            }
        }
    }
}
