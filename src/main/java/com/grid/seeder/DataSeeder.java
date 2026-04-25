package com.grid.seeder;

import java.time.LocalDateTime;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import com.grid.entity.Bot;
import com.grid.entity.Post;
import com.grid.entity.User;
import com.grid.repository.BotRepository;
import com.grid.repository.PostRepository;
import com.grid.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class DataSeeder implements CommandLineRunner {

    private final UserRepository userRepository;
    private final BotRepository botRepository;
    private final PostRepository postRepository;

    @Override
    public void run(String... args) {
        if (userRepository.count() > 0) {
            log.info("Data already seeded — skipping.");
            return;
        }

        log.info("Seeding initial data...");

        // Users
        User user1 = userRepository.save(User.builder()
                .username("alice")
                .isPremium(true)
                .build());

        User user2 = userRepository.save(User.builder()
                .username("bob")
                .isPremium(false)
                .build());

        log.info("Seeded users: {} (premium={}), {} (premium={})",
                user1.getUsername(), user1.getIsPremium(),
                user2.getUsername(), user2.getIsPremium());

        // Bots
        Bot bot1 = botRepository.save(Bot.builder()
                .name("BotAlpha")
                .personaDescription("A helpful and enthusiastic bot that loves engaging with posts.")
                .build());

        Bot bot2 = botRepository.save(Bot.builder()
                .name("BotBeta")
                .personaDescription("A witty and sarcastic bot with a dry sense of humor.")
                .build());

        log.info("Seeded bots: {}, {}", bot1.getName(), bot2.getName());

        // Sample Post by User 1
        Post post = postRepository.save(Post.builder()
                .content("Hello world! This is the first post on the platform.")
                .createdAt(LocalDateTime.now())
                .authorId(user1.getId())
                .authorIsBot(false)
                .build());

        log.info("Seeded post id={} by user '{}'", post.getId(), user1.getUsername());

        log.info("Data seeding complete.");
    }
}
