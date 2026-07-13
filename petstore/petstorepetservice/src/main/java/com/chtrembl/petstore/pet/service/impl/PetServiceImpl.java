package com.chtrembl.petstore.pet.service.impl;

import com.chtrembl.petstore.pet.model.Category;
import com.chtrembl.petstore.pet.model.Pet;
import com.chtrembl.petstore.pet.model.Tag;
import com.chtrembl.petstore.pet.model.entity.PetEntity;
import com.chtrembl.petstore.pet.repository.PetRepository;
import com.chtrembl.petstore.pet.service.PetService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
@Slf4j
@RequiredArgsConstructor
public class PetServiceImpl implements PetService {

    private final PetRepository petRepository;

    @Override
    public List<Pet> findPetsByStatus(List<String> status) {
        log.info("Finding pets with status: {}", status);
        return petRepository.findByStatusIn(status).stream()
                .map(this::toModel)
                .toList();
    }

    @Override
    public Optional<Pet> findPetById(Long petId) {
        log.info("Finding pet with id: {}", petId);
        return petRepository.findById(petId)
                .map(this::toModel);
    }

    @Override
    public List<Pet> getAllPets() {
        log.info("Getting all pets");
        return petRepository.findAll().stream()
                .map(this::toModel)
                .toList();
    }

    @Override
    public int getPetCount() {
        return (int) petRepository.count();
    }

    private Pet toModel(PetEntity entity) {
        Category category = Category.builder()
                .id(entity.getCategory().getId())
                .name(entity.getCategory().getName())
                .build();

        List<Tag> tags = entity.getTags().stream()
                .map(t -> Tag.builder()
                        .id(t.getId())
                        .name(t.getName())
                        .build())
                .toList();

        return Pet.builder()
                .id(entity.getId())
                .name(entity.getName())
                .category(category)
                .photoURL(entity.getPhotoURL())
                .status(Pet.Status.fromValue(entity.getStatus()))
                .tags(tags)
                .build();
    }
}
