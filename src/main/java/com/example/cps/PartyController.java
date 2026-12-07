package com.example.cps;

import com.example.cps.ApiModels.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/parties")
public class PartyController {
    private final PartyService service;

    public PartyController(PartyService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PartyResponse create(@RequestBody CreatePartyRequest r) {
        return service.create(r);
    }

    @GetMapping("/{id}")
    public PartyResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @GetMapping("/{id}/attributes/history")
    public List<AttributeVersion> history(@PathVariable UUID id) {
        return service.history(id);
    }

    @PatchMapping("/{id}/attributes")
    public PartyResponse update(@PathVariable UUID id, @RequestBody UpdateAttributesRequest r) {
        return service.update(id, r);
    }

    @PostMapping("/{id}/activate")
    public PartyResponse activate(@PathVariable UUID id) {
        return service.activate(id);
    }

    @PostMapping("/{id}/merge")
    public PartyResponse merge(@PathVariable UUID id, @RequestBody MergeRequest r) {
        return service.merge(id, r);
    }

    @DeleteMapping("/{id}")
    public PartyResponse anonymize(@PathVariable UUID id, @RequestBody(required = false) AnonymizeRequest r) {
        return service.anonymize(id, r == null ? new AnonymizeRequest("DELETE API") : r);
    }
}
