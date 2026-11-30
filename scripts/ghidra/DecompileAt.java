// Decompila a função que contém cada endereço dado (offsets de arquivo, como no rizin/readelf).
// Uso: analyzeHeadless <dir> <proj> -process <bin> -noanalysis -scriptPath scripts/ghidra \
//        -postScript DecompileAt.java 0xb25d0 0xb33be
import ghidra.app.script.GhidraScript;
import ghidra.app.decompiler.DecompInterface;
import ghidra.app.decompiler.DecompileResults;
import ghidra.program.model.address.Address;
import ghidra.program.model.listing.Function;

public class DecompileAt extends GhidraScript {
    @Override
    public void run() throws Exception {
        DecompInterface di = new DecompInterface();
        di.openProgram(currentProgram);
        for (String a : getScriptArgs()) {
            long off = Long.decode(a);
            Address addr = currentProgram.getImageBase().add(off);
            Function f = getFunctionContaining(addr);
            if (f == null) {
                Function b = getFunctionBefore(addr);
                println("== " + a + ": nenhuma função em " + addr + "; anterior: "
                    + (b == null ? "-" : b.getName() + " @ " + b.getEntryPoint() + " .. " + b.getBody().getMaxAddress()));
                continue;
            }
            DecompileResults r = di.decompileFunction(f, 120, monitor);
            println("== " + a + " -> " + f.getName() + " @ " + f.getEntryPoint() + " (" + f.getBody().getNumAddresses() + " bytes)");
            println(r.decompileCompleted() ? r.getDecompiledFunction().getC() : "FALHOU: " + r.getErrorMessage());
        }
    }
}
