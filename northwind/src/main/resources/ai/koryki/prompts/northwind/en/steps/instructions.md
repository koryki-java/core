- An order is a row of orders. Its products, quantities and prices are in order_details, one row per
  product. Count orders in orders, not in order_details.
- Revenue is the measure revenue of order_details: unit price times quantity, before discount.
- The price of a sale is unit_price in order_details. unit_price in products is today's list price.
- discount in order_details is a fraction: 0.05 means 5 %.
- An employee's manager is an employee too: link employees to itself with VIA reports_to.
- "Which customers have no orders" asks for NOT EXISTS, not for an empty column.
