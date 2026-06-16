import java.util.Scanner;
import java.io.File;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = sc.nextLine();

            // Builtin command: exit
            if (input.equals("exit")) {
                break;

            // Builtin command: echo
            } else if (input.startsWith("echo ")) {

                // substring(5) removes "echo "
                // Example: "echo hello" -> "hello"
                System.out.println(input.substring(5));

            // Builtin command checks for type
            } else if (input.equals("type echo")) {
                System.out.println("echo is a shell builtin");

            } else if (input.equals("type exit")) {
                System.out.println("exit is a shell builtin");

            } else if (input.equals("type type")) {
                System.out.println("type is a shell builtin");

            // Handle: type <command>
            } else if (input.startsWith("type ")) {

                // Extract command name
                // Example: "type ls" -> "ls"
                String command = input.substring(5);

                // Reads an environment variable from the OS
                // PATH contains directories where executables are searched
                // Example:
                // /usr/local/bin:/usr/bin:/bin
                String path = System.getenv("PATH");

                // File.pathSeparator is OS-specific:
                // Linux/Mac -> ":"
                // Windows  -> ";"
                //
                // Splits PATH into individual directories
                String[] dirs = path.split(File.pathSeparator);

                boolean found = false;

                // Search each directory in PATH
                for (int i = 0; i < dirs.length; i++) {

                    // Creates a File object representing:
                    // directory + command
                    //
                    // Example:
                    // dirs[i] = "/usr/bin"
                    // command = "ls"
                    //
                    // Result:
                    // /usr/bin/ls
                    File file = new File(dirs[i], command);

                    // exists() checks if the file exists
                    //
                    // canExecute() checks if the file has
                    // executable permissions
                    //
                    // A shell should only consider executable files
                    if (file.exists() && file.canExecute()) {

                        // getAbsolutePath() returns the full path
                        //
                        // Example:
                        // /usr/bin/ls
                        System.out.println(
                            command + " is " + file.getAbsolutePath()
                        );

                        found = true;
                        break;
                    }
                }

                // No executable found anywhere in PATH
                if (!found) {
                    System.out.println(command + ": not found");
                }

            // Unknown command
            } else {
                System.out.println(input + ": command not found");
            }
        }

        sc.close();
    }
}