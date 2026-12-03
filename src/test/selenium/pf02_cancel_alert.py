"""
Prueba Funcional 2 — PF-02
===========================
Funcionalidad : Cancelacion de alerta desde el historial
Endpoint      : PATCH /api/alerts/{id}/cancel
Pantallas     : login → history → confirmar cancelacion

Estrategia:
  - Obtiene el JWT y crea una alerta SALUD via API
  - Inicia sesion en Selenium y cancela esa alerta desde el historial
  - Verifica por API que el estado final sea CANCELADA

Ejecutar:
  pip install selenium webdriver-manager requests
  python pf02_cancel_alert.py
"""

import os
import time
import unittest

import requests
from selenium import webdriver
from selenium.common.exceptions import TimeoutException
from selenium.webdriver.chrome.options import Options
from selenium.webdriver.chrome.service import Service
from selenium.webdriver.common.by import By
from selenium.webdriver.support import expected_conditions as EC
from selenium.webdriver.support.ui import WebDriverWait
from webdriver_manager.chrome import ChromeDriverManager

BASE_URL = "https://lab.vallegrande.edu.pe/mobile-seguro-app"
API_URL = "https://lab.vallegrande.edu.pe/canete-seguro"
TEST_DNI = os.environ.get("TEST_DNI")
TEST_PASSWORD = os.environ.get("TEST_PASSWORD")
WAIT_TIMEOUT = 20


def require_test_credentials():
    if not TEST_DNI or not TEST_PASSWORD:
        raise RuntimeError("Set TEST_DNI and TEST_PASSWORD environment variables.")


def create_driver() -> webdriver.Chrome:
    options = Options()
    options.add_argument("--no-sandbox")
    options.add_argument("--disable-dev-shm-usage")
    options.add_argument("--window-size=1280,900")
    options.add_argument("--ignore-certificate-errors")
    options.add_experimental_option(
        "prefs", {"profile.default_content_setting_values.geolocation": 1}
    )
    driver = webdriver.Chrome(
        service=Service(ChromeDriverManager().install()),
        options=options,
    )
    driver.execute_cdp_cmd(
        "Emulation.setGeolocationOverride",
        {
            "latitude": -13.0745,
            "longitude": -76.2523,
            "accuracy": 50,
        },
    )
    return driver


def get_jwt() -> str:
    response = requests.post(
        f"{API_URL}/api/auth/login",
        json={"dni": TEST_DNI, "password": TEST_PASSWORD},
        timeout=10,
    )
    response.raise_for_status()
    return response.json()["token"]


def create_alert_via_api(token: str) -> tuple[str, str]:
    response = requests.post(
        f"{API_URL}/api/alerts",
        json={
            "emergencyType": "SALUD",
            "location": {"latitude": -13.0745, "longitude": -76.2523},
            "priority": "ALTA",
        },
        headers={"Authorization": f"Bearer {token}"},
        timeout=10,
    )
    response.raise_for_status()
    payload = response.json()
    alert = payload.get("alert", payload.get("alerta", payload))
    alert_id = alert.get("id")
    alert_code = alert.get("code", alert.get("codigo"))
    if not alert_id or not alert_code:
        raise ValueError(f"Respuesta de creacion sin id o codigo de alerta: {payload}")
    return alert_id, alert_code


def get_alert_status(token: str, alert_id: str) -> str:
    response = requests.get(
        f"{API_URL}/api/alerts/{alert_id}",
        headers={"Authorization": f"Bearer {token}"},
        timeout=10,
    )
    response.raise_for_status()
    payload = response.json()
    status = payload.get("status", payload.get("estado"))
    if not status:
        raise ValueError(f"Respuesta de alerta sin estado: {payload}")
    return status


class TestPF02_CancelAlert(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        require_test_credentials()
        print("\n" + "=" * 60)
        print("PF-02: Cancelacion de alerta desde el historial")
        print("=" * 60)
        print("  [pre] Obteniendo JWT via API...")
        cls.jwt_token = get_jwt()
        print("  [pre] Creando alerta SALUD via API...")
        cls.alert_id, cls.alert_code = create_alert_via_api(cls.jwt_token)
        print(f"  [pre] Alerta creada: {cls.alert_code} (id={cls.alert_id})")
        cls.driver = create_driver()
        cls.wait = WebDriverWait(cls.driver, WAIT_TIMEOUT)

    @classmethod
    def tearDownClass(cls):
        driver = getattr(cls, "driver", None)
        if driver is not None:
            driver.quit()

    def _login_and_open_history(self):
        self.driver.get(BASE_URL)
        try:
            WebDriverWait(self.driver, 4).until(
                EC.element_to_be_clickable(
                    (By.XPATH, "//*[contains(text(),'Omitir')] | //*[@aria-label='Omitir']")
                )
            ).click()
        except TimeoutException:
            pass

        dni_field = self.wait.until(
            EC.element_to_be_clickable(
                (
                    By.XPATH,
                    "//input[@autocomplete='username'] | "
                    "//input[@placeholder='12345678']",
                )
            )
        )
        dni_field.clear()
        dni_field.send_keys(TEST_DNI)

        password_field = self.wait.until(
            EC.element_to_be_clickable(
                (
                    By.XPATH,
                    "//input[@autocomplete='current-password'] | "
                    "//input[@type='password']",
                )
            )
        )
        password_field.clear()
        password_field.send_keys(TEST_PASSWORD)

        self.wait.until(
            EC.element_to_be_clickable(
                (By.XPATH, "//*[@role='button'][@aria-label='Iniciar sesión']")
            )
        ).click()
        self.wait.until(
            EC.any_of(
                EC.presence_of_element_located(
                    (By.XPATH, "//*[contains(text(),'SOS')]")
                ),
                EC.url_contains("/home"),
            )
        )

        try:
            self.wait.until(
                EC.element_to_be_clickable(
                    (By.XPATH, "//*[contains(text(),'Historial')]")
                )
            ).click()
        except TimeoutException:
            self.driver.get(f"{BASE_URL}/history")

        self.wait.until(
            lambda driver: any(
                button.is_displayed()
                for button in driver.find_elements(
                    By.XPATH,
                    "//*[self::button or @role='button']["
                    "contains(translate(normalize-space(.), 'CANCELAR', 'cancelar'), 'cancelar') "
                    "or contains(translate(@aria-label, 'CANCELAR', 'cancelar'), 'cancelar')]",
                )
            )
        )

    def _find_latest_alert_cancel_button(self):
        buttons = self.driver.find_elements(
            By.XPATH,
            "//*[self::button or @role='button']["
            "contains(translate(normalize-space(.), 'CANCELAR', 'cancelar'), 'cancelar') "
            "or contains(translate(@aria-label, 'CANCELAR', 'cancelar'), 'cancelar')]",
        )
        return next(
            (
                button
                for button in buttons
                if button.is_displayed() and button.is_enabled()
            ),
            None,
        )

    def _confirm_cancellation(self):
        try:
            alert = WebDriverWait(self.driver, 2).until(EC.alert_is_present())
            alert.accept()
            return
        except TimeoutException:
            pass

        dialogs = self.driver.find_elements(
            By.XPATH, "//*[@role='dialog' or @role='alertdialog']"
        )
        for dialog in dialogs:
            if not dialog.is_displayed():
                continue
            buttons = dialog.find_elements(
                By.XPATH, ".//*[@role='button' or self::button]"
            )
            for button in buttons:
                label = " ".join(
                    (
                        button.text,
                        button.get_attribute("aria-label") or "",
                    )
                ).lower()
                if any(
                    phrase in label
                    for phrase in ("confirmar", "sí, cancelar", "si, cancelar", "cancelar alerta")
                ):
                    button.click()
                    return

    def _wait_for_cancelled_status(self):
        deadline = time.monotonic() + WAIT_TIMEOUT
        status = "desconocido"
        while time.monotonic() < deadline:
            status = get_alert_status(self.jwt_token, self.alert_id)
            if status.upper() in ("CANCELADA", "CANCELLED"):
                return status
            time.sleep(1)
        self.fail(f"La alerta quedó en estado {status}, se esperaba CANCELADA")

    def test_cancel_alert_created_via_api(self):
        self._login_and_open_history()

        # El historial ordena lo mas reciente primero; esta prueba acaba de crear la alerta.
        cancel_button = self._find_latest_alert_cancel_button()
        self.assertIsNotNone(
            cancel_button,
            "No se encontro el boton Cancelar de la alerta mas reciente",
        )
        print(f"  [1] Haciendo clic en Cancelar para {self.alert_code}...")
        cancel_button.click()
        print("  [2] Clic en Cancelar realizado")
        self._confirm_cancellation()

        status = self._wait_for_cancelled_status()
        self.assertIn(status.upper(), ("CANCELADA", "CANCELLED"))
        print(f"  [OK] {self.alert_code} cancelada desde el historial: {status}")


if __name__ == "__main__":
    unittest.main(verbosity=2)
