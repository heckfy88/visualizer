package com.acme.fixture.service;

import com.acme.fixture.kafka.ConstantPublisher;
import org.springframework.stereotype.Component;

/** A call chain deeper than the walker's limit. */
@Component
public class Deep {

    private final ConstantPublisher publisher;

    public Deep(ConstantPublisher publisher) {
        this.publisher = publisher;
    }

    public void d01() {
        d02();
    }

    public void d02() {
        d03();
    }

    public void d03() {
        d04();
    }

    public void d04() {
        d05();
    }

    public void d05() {
        d06();
    }

    public void d06() {
        d07();
    }

    public void d07() {
        d08();
    }

    public void d08() {
        d09();
    }

    public void d09() {
        d10();
    }

    public void d10() {
        d11();
    }

    public void d11() {
        d12();
    }

    public void d12() {
        d13();
    }

    public void d13() {
        d14();
    }

    public void d14() {
        d15();
    }

    public void d15() {
        d16();
    }

    public void d16() {
        d17();
    }

    public void d17() {
        d18();
    }

    public void d18() {
        d19();
    }

    public void d19() {
        d20();
    }

    public void d20() {
        d21();
    }

    public void d21() {
        d22();
    }

    public void d22() {
        d23();
    }

    public void d23() {
        d24();
    }

    public void d24() {
        publisher.publishLiteral();
    }

}
