package com.example;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class GreetingTest {

    @Test
    void hello() {
        assertThat(new Greeting().hello("Ada")).isEqualTo("Hello Ada");
    }
}
