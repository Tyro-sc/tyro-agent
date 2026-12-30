# Tyro Functional UI Testing DSL Reference (Core + HTML5)

## Core Conventions
- Language: Groovy 6 with JUnit 6 (`org.junit.jupiter.api.*`).
- Static DSL import: `import static sc.tyro.core.Tyro.*`
- Browser lifecycle fixture: projects typically provide a local JUnit 6 extension (e.g., `@ExtendWith(TyroExtension)` in the project's test package) that manages WebDriver / `WebBundle` lifecycle; do not assume `TyroExtension` is exported by `sc.tyro.core.Tyro.*`.
- Navigation: `visit 'https://...'` (or relative/base URL configured in `setUp()`).
- Never use raw Selenium or WebDriver APIs (`org.openqa.selenium.*`, `By.xpath`, `By.cssSelector`, `driver.findElement`) inside test methods. Always use Tyro's semantic components and DSL.

## Shared Component States
All Tyro components support:
`enabled`, `disabled`, `available`, `missing`, `visible`, `hidden`, `contain(...)`, `notContain(...)`

## Finding Semantic Components
- `heading('Text')` — `<h1>..<h6>` (`Heading`: property `text`)
- `field('Label')` — `<input>` / `<textarea>` (`Field`: states `empty`, `filled`, `readOnly`, `required`, `optional`, `valid`, `invalid`, `focused`; properties `label`, `placeholder`, `value`, `length`, `errorMessage`; actions `fill`, `clear`)
- `dropdown('Label')` — `<select>` (`Dropdown`: states `empty`, `filled`, `valid`, `invalid`; properties `label`, `items`, `selectedItem`, `errorMessage`; action `select`)
- `listBox('Label')` — `<select multiple>` (`ListBox`: `items`, `selectedItems`; actions `select`, `unselect`)
- `comboBox('Label')` — `<input list>` + `<datalist>` (`ComboBox`: `fill`, `clear`, `select`)
- `checkbox('Label')` / `radio('Label')` — states `checked`, `unchecked`; actions `check`, `uncheck`
- `button('Text')` — `<button>`, `input[type=submit|button|reset]` (`Button`: property `text`; action `clickOn`)
- `link('Text')` — `<a>` (`Link`: properties `text`, `reference`; action `clickOn`)
- `form()` / `form('Name')` — `<form>` (`Form`: states `valid`, `invalid`; actions `submit`, `reset`)
- `image('Alt')` — `<img>` (`Image`: property `reference`)
- `listView()` — `<ul>`/`<ol>` (`ListView`: `empty`, `items`)
- `dataGrid()` — `<table>` (`DataGrid`: headers, rows, cells)

## Interacting with Components
- `fill email with 'user@example.org'`
- `clear email`
- `on languages select 'FR'`
- `on multiSelect unselect 'EN'`
- `clickOn button('Submit')`
- `check checkbox('Remember me')`
- `submit form` / `reset form`

## Assertions (`should { ... }`)
```groovy
email.should {
    be visible
    be empty
}

languages.should {
    be visible
    have 2.items
    have items('EN', 'FR')
    have selectedItem('EN')
}

form.should {
    be visible
    contain(email, password, languages)
}
```

## JUnit 6 Starter Example
```groovy
package sc.tyro.starter.junit6

import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith

import static sc.tyro.core.Tyro.*

// Assumes a project-local TyroExtension fixture in the target test suite
@ExtendWith(TyroExtension)
class LoginPageTest {
    @BeforeEach
    void setUp() {
        visit 'http://localhost:8080/login'
    }

    @Test
    @DisplayName("Should submit valid credentials")
    void should_submit_valid_credentials() {
        heading('Login Form').should { be visible }

        var email = field('Email')
        var password = field('Password')
        fill email with 'my@email.org'
        fill password with '123456'
        clickOn button('Sign in')
    }
}
```
