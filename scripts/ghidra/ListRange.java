// Lista instruções de um intervalo: -postScript ListRange.java 0x28dd0 0x28e10
import ghidra.app.script.GhidraScript;
import ghidra.program.model.listing.*;
import ghidra.program.model.address.*;

public class ListRange extends GhidraScript {
    @Override
    public void run() throws Exception {
        String[] a = getScriptArgs();
        Address s = toAddr(Long.decode(a[0])), e = toAddr(Long.decode(a[1]));
        InstructionIterator it = currentProgram.getListing().getInstructions(s, true);
        while (it.hasNext()) {
            Instruction i = it.next();
            if (i.getAddress().compareTo(e) > 0) break;
            println(i.getAddress() + "  " + i);
        }
    }
}
