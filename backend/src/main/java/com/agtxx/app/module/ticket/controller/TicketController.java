package com.agtxx.app.module.ticket.controller;

import com.agtxx.app.common.BizException;
import com.agtxx.app.common.Result;
import com.agtxx.app.module.ticket.entity.Ticket;
import com.agtxx.app.module.ticket.service.TicketService;
import com.agtxx.app.security.AuthContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/tickets")
public class TicketController {

    private final TicketService ticketService;

    public TicketController(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    private AuthContext.CurrentUser cu() {
        AuthContext.CurrentUser u = AuthContext.current();
        if (u == null) {
            throw new BizException(401, "未登录");
        }
        return u;
    }

    @GetMapping
    public Result<List<Ticket>> list() {
        return Result.ok(ticketService.listFor(cu()));
    }

    @PatchMapping("/{id}/status")
    public Result<Ticket> status(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        String status = body.get("status") == null ? null : String.valueOf(body.get("status"));
        return Result.ok(ticketService.updateStatus(id, status, cu()));
    }
}
