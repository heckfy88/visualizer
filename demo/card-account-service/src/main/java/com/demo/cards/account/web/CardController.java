package com.demo.cards.account.web;

import com.demo.cards.account.model.CardView;
import com.demo.cards.account.model.EmbossData;
import com.demo.cards.account.service.AccountService;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/cards")
public class CardController {

    private final AccountService accounts;

    public CardController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/{cardId}")
    public CardView get(@PathVariable String cardId) {
        return accounts.view(cardId);
    }

    @Operation(summary = "Read what to emboss on a card")
    @GetMapping("/{cardId}/emboss-data")
    public EmbossData embossData(@PathVariable String cardId) {
        return accounts.embossData(cardId);
    }
}
