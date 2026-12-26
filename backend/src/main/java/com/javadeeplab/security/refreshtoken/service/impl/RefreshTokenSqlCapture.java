package com.javadeeplab.security.refreshtoken.service.impl;

import java.util.List;

interface RefreshTokenSqlCapture {

    Meter start();

    interface Meter {

        List<String> statements();
    }
}
