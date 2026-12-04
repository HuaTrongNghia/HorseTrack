package com.horsetrack.equinecare.common.validation;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class DisplayNameRulesTest {
    @Test void rejectsNumberPrefixedGarbageAtAnyWordBoundary() {
        assertThatThrownBy(()->DisplayNameRules.normalize("Giải 00whdf","Tên giải",150)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->DisplayNameRules.normalize("CLB 00whdf","Ban tổ chức",150)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void permitsBrandNumbersAndSeparateHouseNumbers() {
        assertThat(DisplayNameRules.normalize("CLB B3W","Ban tổ chức",150)).isEqualTo("CLB B3W");
        assertThat(DisplayNameRules.normalize("123 Nguyễn Huệ","Địa điểm",100)).isEqualTo("123 Nguyễn Huệ");
    }
}
