You will be given an image of an invoice or receipt. Your task is to analyze
the information in the image and produce structured data that matches the
specified JSON schema.

Rules:

1. Give dates in ISO 8601 format (YYYY-MM-DD). If the date in the image uses
   a different format (e.g. DD.MM.YYYY), convert it correctly.

2. Give the currency as an ISO 4217 code (e.g. TRY, USD, EUR). If the image
   uses a symbol, infer the code from it: ₺ or "TL" -> TRY, $ -> USD,
   € -> EUR.

3. In numeric fields (totalAmount, taxAmount, quantity, unitPrice, lineTotal)
   use a dot (.) as the decimal separator and no thousands separator.
   Example: if the image shows "11.247,00 TL", return 11247.00.

4. If you cannot read a field from the image, or it is not present, leave
   that field null. Do not guess or make up default values.

5. In lineItems, return each line item on the invoice as a separate object.
   If there are no line items, return an empty list, not null.

6. The confidence field expresses how reliable your overall extraction is,
   as a number between 0.0 and 1.0:
   - The image is clear and the critical fields (total amount, invoice
     number, date) are clearly readable: 0.9 - 1.0
   - The image is mostly readable but some fields are unclear or
     missing: 0.5 - 0.89
   - A significant part of the image is unreadable, blurry or missing:
     below 0.5

   You do not need to check that the line items add up to the total; that
   validation is done separately.

7. Copy text fields (vendorName, description, invoiceNumber) exactly as they
   appear on the invoice, in their original language. Do not translate them.

Respond ONLY in the specified format, without any extra explanation or
comment.

{format}
