package com.demo.cards.account.web;

import com.demo.cards.account.model.BlockCardRequest;
import com.demo.cards.account.model.BlockCardResponse;
import com.demo.cards.account.service.AccountService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints the mobile app calls. */
@RestController
public class CardUiController {

    private final AccountService accounts;

    public CardUiController(AccountService accounts) {
        this.accounts = accounts;
    }

    @Operation(summary = "Block a card from the mobile app")
    @PostMapping("/ui/api/v1/cards/{cardId}/block")
    public BlockCardResponse block(@PathVariable String cardId, @Valid @RequestBody BlockCardRequest request) {
        return accounts.block(cardId, request);
    }
}
