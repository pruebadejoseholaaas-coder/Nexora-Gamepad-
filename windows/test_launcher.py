import unittest

from launcher import DEFAULT_INPUT_MODE, extract_pairing_code


class PairingCodeParsingTests(unittest.TestCase):
    def test_keyboard_is_the_default_mode(self):
        self.assertEqual(DEFAULT_INPUT_MODE, 'keyboard')

    def test_extracts_current_receiver_message(self):
        self.assertEqual(
            extract_pairing_code("Código de emparejamiento (introdúcelo en Android): 004219"),
            "004219",
        )

    def test_accepts_case_variations(self):
        self.assertEqual(
            extract_pairing_code("CÓDIGO DE EMPAREJAMIENTO: 123456"),
            "123456",
        )

    def test_rejects_missing_or_malformed_code(self):
        self.assertIsNone(extract_pairing_code("Código de emparejamiento: 12345"))
        self.assertIsNone(extract_pairing_code("Código de emparejamiento: 1234567"))
        self.assertIsNone(extract_pairing_code("El receptor está escuchando en UDP 26760"))
        self.assertIsNone(extract_pairing_code("Código de emparejamiento: ABCDEF"))


if __name__ == "__main__":
    unittest.main()
