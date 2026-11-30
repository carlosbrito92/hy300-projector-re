// Cria função em blocos de `case` que o Ghidra não alcançou (ex.: tabela de saltos de onTransact) e salva no projeto.
// Endereços são offsets de arquivo (rizin/readelf); o script soma a base da imagem. Thumb: força TMode=1.
// Uso: analyzeHeadless <dir> <proj> -process <bin> -noanalysis -scriptPath scripts/ghidra \
//        -postScript CreateFunctionAt.java 0xc6420 [0x...]
import ghidra.app.script.GhidraScript;
import ghidra.program.model.address.Address;
import ghidra.program.model.lang.Register;
import java.math.BigInteger;

public class CreateFunctionAt extends GhidraScript {
    @Override
    public void run() throws Exception {
        Register tmode = currentProgram.getRegister("TMode");
        for (String a : getScriptArgs()) {
            Address addr = currentProgram.getImageBase().add(Long.decode(a));
            currentProgram.getProgramContext().setValue(tmode, addr, addr, BigInteger.ONE);
            clearListing(addr, addr.add(1));
            boolean ok = disassemble(addr);
            var f = createFunction(addr, "case_" + a.replace("0x", ""));
            println("== " + a + " -> " + addr + " disasm=" + ok + " funcao=" + (f == null ? "FALHOU" : f.getName() + " " + f.getBody().getNumAddresses() + " bytes"));
        }
    }
}
