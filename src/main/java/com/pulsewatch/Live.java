package com.pulsewatch;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

@Component
public class Live extends TextWebSocketHandler {
    private final Set<WebSocketSession> sessions = ConcurrentHashMap.newKeySet();

    @Override
    public void afterConnectionEstablished(WebSocketSession s) { sessions.add(s); }

    @Override
    public void afterConnectionClosed(WebSocketSession s, CloseStatus status) { sessions.remove(s); }

    public void broadcast() {
        for (WebSocketSession s : sessions) {
            try {
                synchronized (s) { if (s.isOpen()) s.sendMessage(new TextMessage("u")); }
            } catch (Exception e) { sessions.remove(s); }
        }
    }
}
