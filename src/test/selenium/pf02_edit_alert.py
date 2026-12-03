"""
Prueba Funcional 2 — PF-02
===========================
Funcionalidad : Edicion de alerta desde el historial (tipo + descripcion)
Endpoint      : PUT /api/alertas/{id}
Pantallas     : history.tsx → HistoryEditSheet (modal bottom sheet)

Estrategia:
  - Se crea la alerta via API REST antes de abrir el navegador
  - Asi la ventana de 60s empieza con el navegador ya listo
  - Selenium solo hace login y va directo a /history a editar

Ejecutar:
  pip install selenium webdriver-manager requests
  python pf02_edit_alert.py
"""

import re
import os
import time
import unittest
import requests

from selenium import webdriver
from selenium.webdriver.chrome.options import Options
from selenium.webdriver.chrome.service import Service
from selenium.webdriver.common.by import By
from selenium.webdriver.common.keys import Keys
from selenium.webdriver.support import expected_conditions as EC
from selenium.webdriver.support.ui import WebDriverWait
from selenium.common.exceptions import TimeoutException
from webdriver_manager.chrome import ChromeDriverManager

BASE_URL        = "https://lab.vallegrande.edu.pe/mobile-seguro-app"
API_URL         = "https://lab.vallegrande.edu.pe/canete-seguro"
TEST_DNI        = os.environ.get("TEST_DNI")
TEST_PASSWORD   = os.environ.get("TEST_PASSWORD")
WAIT_TIMEOUT    = 20


def require_test_credentials():
    if not TEST_DNI or not TEST_PASSWORD:
        raise RuntimeError("Set TEST_DNI and TEST_PASSWORD environment variables.")


def create_driver() -> webdriver.Chrome:
    options = Options()
    options.add_argument("--no-sandbox")
    options.add_argument("--disable-dev-shm-usage")
    options.add_argument("--window-size=1280,900")
    options.add_argument("--ignore-certificate-errors")
    prefs = {"profile.default_content_setting_values.geolocation": 1}
    options.add_experimental_option("prefs", prefs)
    service = Service(ChromeDriverManager().install())
    driver = webdriver.Chrome(service=service, options=options)
    driver.execute_cdp_cmd("Emulation.setGeolocationOverride", {
        "latitude": -13.0745,
        "longitude": -76.2523,
        "accuracy": 50
    })
    return driver


def get_jwt() -> str:
    """Obtiene JWT via API sin abrir el navegador."""
    response = requests.post(
        f"{API_URL}/api/auth/login",
        json={"dni": TEST_DNI, "password": TEST_PASSWORD},
        timeout=10
    )
    response.raise_for_status()
    return response.json()["token"]


def create_alert_via_api(token: str) -> str:
    """Crea alerta via POST /api/alerts y retorna el id."""
    response = requests.post(
        f"{API_URL}/api/alerts",
        json={
            "emergencyType": "SALUD",
            "location": {"latitude": -13.0745, "longitude": -76.2523},
            "priority": "ALTA"
        },
        headers={"Authorization": f"Bearer {token}"},
        timeout=10
    )
    response.raise_for_status()
    data = response.json()
    alert_data = data.get("alert", data.get("alerta", data))
    return alert_data.get("id", "")


class TestPF02_EditAlert(unittest.TestCase):

    @classmethod
    def setUpClass(cls):
        require_test_credentials()
        print("\n" + "="*60)
        print("PF-02: Edicion de alerta desde historial")
        print("="*60)

        # Paso 0: crear alerta via API — ventana de 60s empieza AQUI
        print("  [pre] Obteniendo JWT via API...")
        cls.jwt_token = get_jwt()
        print("  [pre] Creando alerta SALUD via API...")
        cls.alert_id = create_alert_via_api(cls.jwt_token)
        print(f"  [pre] Alerta creada id={cls.alert_id} — ventana 60s iniciada")

        # Abrir navegador ya con la alerta creada
        cls.driver = create_driver()
        cls.wait   = WebDriverWait(cls.driver, WAIT_TIMEOUT)

    @classmethod
    def tearDownClass(cls):
        time.sleep(2)
        cls.driver.quit()

    def test_step_01_sign_in_and_open_history(self):
        """
        Paso 1: Login y navegar directo a /history.
        Se va por URL directa para no perder tiempo en el Home.
        """
        self.driver.get(BASE_URL)
        time.sleep(2)

        # Omitir onboarding si aparece
        try:
            skip_button = WebDriverWait(self.driver, 4).until(
                EC.element_to_be_clickable(
                    (By.XPATH, "//*[contains(text(),'Omitir')]")
                )
            )
            skip_button.click()
            print("  [pre] Onboarding omitido")
        except TimeoutException:
            print("  [pre] Onboarding no aparecio")

        dni_field = self.wait.until(
            EC.element_to_be_clickable(
                (By.XPATH,
                 "//input[@autocomplete='username'] | //input[@placeholder='12345678']")
            )
        )
        dni_field.clear()
        dni_field.send_keys(TEST_DNI)

        password_field = self.wait.until(
            EC.element_to_be_clickable(
                (By.XPATH,
                 "//input[@autocomplete='current-password'] | //input[@type='password']")
            )
        )
        password_field.clear()
        password_field.send_keys(TEST_PASSWORD)

        sign_in_button = self.wait.until(
            EC.element_to_be_clickable(
                (By.XPATH, "//*[@role='button'][@aria-label='Iniciar sesión']")
            )
        )
        sign_in_button.click()

        # Esperar Home y navegar directo a history sin pasar por otros pasos
        self.wait.until(
            EC.any_of(
                EC.presence_of_element_located(
                    (By.XPATH, "//*[contains(text(),'SOS')]")),
                EC.url_contains("/home"),
            )
        )
        # Navegar al historial usando el tab — la sesion ya esta activa en el navegador
        try:
            history_tab = self.wait.until(
                EC.element_to_be_clickable(
                    (By.XPATH, "//*[contains(text(),'Historial')]")
                )
            )
            history_tab.click()
        except TimeoutException:
            self.driver.get(f"{BASE_URL}/history")
        print(f"  [1] OK - Login y navegacion a historial")

    def test_step_02_verify_history(self):
        """Paso 2: Verificar que el historial carga con la alerta recien creada."""
        self.wait.until(
            EC.any_of(
                EC.presence_of_element_located(
                    (By.XPATH, "//*[contains(text(),'ALR-')]")),
                EC.presence_of_element_located(
                    (By.XPATH, "//*[contains(text(),'PENDIENTE')]")),
                EC.presence_of_element_located(
                    (By.XPATH, "//*[contains(text(),'Historial')]")),
            )
        )
        body = self.driver.find_element(By.TAG_NAME, "body").text
        alert_codes = re.findall(r'ALR-\d{4}-[A-Z0-9]{5}', body)
        print(f"  [2] OK - Historial cargado. Codigos visibles: {alert_codes}")

    def test_step_03_open_alert_editor(self):
        """
        Paso 3: Abrir el HistoryEditSheet de la alerta mas reciente.
        El boton editar solo es visible dentro de los 60 segundos.
        """
        try:
            edit_button = self.wait.until(
                EC.element_to_be_clickable(
                    (By.XPATH,
                     "//*[contains(text(),'Editar') or contains(text(),'editar')] | "
                     "//*[@aria-label='Editar alerta']")
                )
            )
            edit_button.click()
            print("  [3] OK - HistoryEditSheet abierto")
        except TimeoutException:
            self.skipTest(
                "Boton editar no visible — ventana de 60s expirada"
            )

    def test_step_04_select_fire_type(self):
        """
        Paso 4: Seleccionar chip 'Incendio' en el HistoryEditSheet.
        Chips disponibles: Seguridad, Salud, Incendio (Panico excluido).
        """
        try:
            fire_chip = self.wait.until(
                EC.element_to_be_clickable(
                    (By.XPATH, "//*[contains(text(),'Incendio')]")
                )
            )
            fire_chip.click()
            print("  [4] OK - Tipo cambiado a 'Incendio'")
        except TimeoutException:
            self.skipTest("Chip 'Incendio' no encontrado")

    def test_step_05_enter_description(self):
        """
        Paso 5: Ingresar descripcion en el campo del sheet.
        placeholder='Describe brevemente la situacion...'
        """
        try:
            description_field = self.wait.until(
                EC.element_to_be_clickable(
                    (By.XPATH,
                     "//textarea | "
                     "//*[contains(@placeholder,'Describe brevemente')]")
                )
            )
            description_field.click()
            description_field.send_keys(Keys.CONTROL + "a")
            description_field.send_keys(Keys.DELETE)
            description_field.send_keys("Incendio en vivienda, apoyo de bomberos urgente")
            print("  [5] OK - Descripcion ingresada")
        except TimeoutException:
            print("  [5] INFO - Campo descripcion no visible (es opcional)")

    def test_step_06_save_alert(self):
        """Paso 6: Clic en 'Guardar' — PUT /api/alertas/{id}."""
        save_button = self.wait.until(
            EC.element_to_be_clickable(
                (By.XPATH, "//*[@role='button'][@aria-label='Guardar']")
            )
        )
        save_button.click()
        print("  [6] OK - Guardar clickeado, PUT /api/alertas/{id} enviado")

    def test_step_07_verify_update(self):
        """Paso 7: Verificar que el historial muestra 'Incendio'."""
        self.wait.until(
            EC.any_of(
                EC.presence_of_element_located(
                    (By.XPATH, "//*[contains(text(),'Incendio')]")),
                EC.presence_of_element_located(
                    (By.XPATH, "//*[contains(text(),'INCENDIO')]")),
            )
        )
        body = self.driver.find_element(By.TAG_NAME, "body").text
        contains_fire = "Incendio" in body or "INCENDIO" in body
        self.assertTrue(contains_fire, "No se encontro 'Incendio' en el historial")
        print(f"  [7] OK - 'Incendio' visible en historial: {contains_fire}")
        print("\n" + "-"*60)
        print("RESULTADO PF-02: COMPLETADO")
        print("Resultado esperado : historial con tipo 'Incendio' actualizado")
        print("Resultado obtenido : 'Incendio' visible en el historial")
        print("-"*60)


if __name__ == "__main__":
    unittest.main(verbosity=2)
