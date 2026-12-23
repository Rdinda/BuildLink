import com.sun.jdi.Bootstrap;
import com.sun.jdi.ReferenceType;
import com.sun.jdi.VirtualMachine;
import java.io.IOException;
import java.net.ConnectException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Envia as classes recém-compiladas ao jogo aberto. Argumentos: porta e pasta das classes. */
public class HotSwap {
    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[1]);
        VirtualMachine game;
        try {
            game = attach(args[0]);
        } catch (ConnectException e) {
            System.err.println("O jogo não está aberto no modo de troca a quente. Abra com: .\\gradlew.bat runClient -Photswap");
            System.exit(1);
            return;
        }

        int updated = 0;
        boolean needsRestart = false;
        try {
            List<Path> files;
            try (Stream<Path> walk = Files.walk(root)) {
                files = walk.filter(file -> file.toString().endsWith(".class")).toList();
            }
            for (Path file : files) {
                String relative = root.relativize(file).toString();
                String name = relative.substring(0, relative.length() - ".class".length()).replace('\\', '.').replace('/', '.');
                // Classes ainda não carregadas são lidas do disco quando o jogo precisar delas.
                for (ReferenceType type : game.classesByName(name)) {
                    try {
                        game.redefineClasses(Map.of(type, Files.readAllBytes(file)));
                        updated++;
                    } catch (UnsupportedOperationException | LinkageError e) {
                        needsRestart = true;
                        System.err.println("Exige reiniciar o jogo: " + name + " (" + e.getMessage() + ")");
                    }
                }
            }
        } finally {
            game.dispose();
        }
        System.out.println("Classes atualizadas no jogo: " + updated);
        if (needsRestart) {
            System.exit(1);
        }
    }

    private static VirtualMachine attach(String port) throws Exception {
        var connector = Bootstrap.virtualMachineManager().attachingConnectors().stream()
                .filter(candidate -> candidate.name().equals("com.sun.jdi.SocketAttach"))
                .findFirst()
                .orElseThrow(() -> new IOException("Conector de depuração indisponível neste Java"));
        var arguments = connector.defaultArguments();
        arguments.get("hostname").setValue("127.0.0.1");
        arguments.get("port").setValue(port);
        return connector.attach(arguments);
    }
}
