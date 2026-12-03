package com.eclanarena.results;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Host removes an entry from an ongoing tournament; its open matches are voided. */
@RestController
public class RetireController {
    private final ResultService results;

    public RetireController(ResultService results) {
        this.results = results;
    }

    @PostMapping("/api/v1/tournaments/{id}/entries/{entryId}/retire")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void retire(@PathVariable String id, @PathVariable String entryId,
                       @RequestBody ResultService.RetireRequest req) {
        results.retire(id, entryId, req);
    }
}
