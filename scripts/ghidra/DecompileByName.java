// Decompila funções cujo nome contém cada argumento (casa por substring, ex.: SetMirrorMode).
// Uso: analyzeHeadless <dir> <proj> -process <bin> -noanalysis -readOnly -scriptPath scripts/ghidra \
//        -postScript DecompileByName.java SetMirrorMode doSetLvdsOSDVMirror
import ghidra.app.script.GhidraScript;
import ghidra.app.decompiler.DecompInterface;
import ghidra.app.decompiler.DecompileResults;
import ghidra.program.model.listing.Function;
import ghidra.program.model.listing.FunctionIterator;

public class DecompileByName extends GhidraScript {
    @Override
    public void run() throws Exception {
        DecompInterface di = new DecompInterface();
        di.openProgram(currentProgram);
        for (String want : getScriptArgs()) {
            boolean found = false;
            FunctionIterator it = currentProgram.getFunctionManager().getFunctions(true);
            while (it.hasNext()) {
                Function f = it.next();
                if (f.isThunk() || !f.getName().contains(want)) continue;
                found = true;
                DecompileResults r = di.decompileFunction(f, 120, monitor);
                println("== " + want + " -> " + f.getName() + " @ " + f.getEntryPoint() + " (" + f.getBody().getNumAddresses() + " bytes)");
                println(r.decompileCompleted() ? r.getDecompiledFunction().getC() : "FALHOU: " + r.getErrorMessage());
            }
            if (!found) println("== " + want + ": nenhuma função com esse nome");
        }
    }
}
