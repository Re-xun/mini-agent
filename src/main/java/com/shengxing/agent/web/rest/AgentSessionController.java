package com.shengxing.agent.web.rest;

import com.shengxing.agent.api.model.dto.CreateSessionRequest;
import com.shengxing.agent.api.model.dto.UpdateSessionRequest;
import com.shengxing.agent.api.model.vo.ResVo;
import com.shengxing.agent.api.model.vo.SessionDetailVo;
import com.shengxing.agent.api.model.vo.SessionSummaryVo;
import com.shengxing.agent.service.SessionService;
import com.shengxing.agent.service.tool.TodoItem;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST endpoints for multi-window session management.
 */
@RestController
@RequestMapping("/api/agent/sessions")
public class AgentSessionController {

    private final SessionService sessionService;

    public AgentSessionController(SessionService sessionService) {
        this.sessionService = sessionService;
    }

    @PostMapping
    public ResVo<SessionSummaryVo> createSession(@RequestBody CreateSessionRequest request) {
        return ResVo.ok(sessionService.createSession(
                request != null ? request.getUserId() : null,
                request != null ? request.getSessionId() : null,
                request != null ? request.getTitle() : null
        ));
    }

    @GetMapping
    public ResVo<List<SessionSummaryVo>> listSessions(@RequestParam("userId") String userId) {
        return ResVo.ok(sessionService.listSessions(userId));
    }

    @GetMapping("/{sessionId}")
    public ResVo<SessionDetailVo> getSessionDetail(@PathVariable("sessionId") String sessionId,
                                                   @RequestParam("userId") String userId) {
        return ResVo.ok(sessionService.getSessionDetail(userId, sessionId));
    }

    @PatchMapping("/{sessionId}")
    public ResVo<SessionSummaryVo> renameSession(@PathVariable("sessionId") String sessionId,
                                                 @RequestBody UpdateSessionRequest request) {
        return ResVo.ok(sessionService.renameSession(
                request != null ? request.getUserId() : null,
                sessionId,
                request != null ? request.getTitle() : null
        ));
    }

    @DeleteMapping("/{sessionId}")
    public ResVo<Boolean> deleteSession(@PathVariable("sessionId") String sessionId,
                                        @RequestParam("userId") String userId) {
        return ResVo.ok(sessionService.deleteSession(userId, sessionId));
    }

    @PostMapping("/{sessionId}/todos/{todoId}/toggle")
    public ResVo<TodoItem> toggleTodo(@PathVariable("sessionId") String sessionId,
                                      @PathVariable("todoId") String todoId,
                                      @RequestParam("userId") String userId) {
        return ResVo.ok(sessionService.toggleTodo(userId, sessionId, todoId));
    }

    @DeleteMapping("/{sessionId}/todos/{todoId}")
    public ResVo<Boolean> deleteTodo(@PathVariable("sessionId") String sessionId,
                                     @PathVariable("todoId") String todoId,
                                     @RequestParam("userId") String userId) {
        return ResVo.ok(sessionService.deleteTodo(userId, sessionId, todoId));
    }

    @PostMapping("/{sessionId}/compress")
    public ResVo<SessionDetailVo> compressSession(@PathVariable("sessionId") String sessionId,
                                                  @RequestParam("userId") String userId) {
        return ResVo.ok(sessionService.compressSessionNow(userId, sessionId));
    }
}
