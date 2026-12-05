package client;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public class BlackjackConnection implements AutoCloseable {
    private final Socket socket;
    private final BufferedReader input;
    private final PrintWriter output;

    public BlackjackConnection(String host, int port) throws IOException {
        socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(host, port), 5000);
            socket.setSoTimeout(10000);
            input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            output = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
        } catch (IOException e) {
            socket.close();
            throw e;
        }
    }

    public synchronized String send(String command) throws IOException {
        if (socket.isClosed()) throw new IOException("Connection is closed");
        output.println(command);
        if (output.checkError()) throw new IOException("Could not send command");
        String response = input.readLine();
        if (response == null) throw new IOException("Server disconnected");
        return response;
    }

    @Override public void close() throws IOException {
        socket.close();
    }
}
