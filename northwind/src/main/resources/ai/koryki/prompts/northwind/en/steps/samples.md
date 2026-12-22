Question: Which five product categories brought in the most revenue in 2023?
FIND orders o, o order_details od, od products p, p categories c
FILTER o.order_date BETWEEN "2023-01-01" AND "2023-12-31"
FETCH c.category_name category, agg(od.revenue) revenue DESC
LIMIT 5

Question: Which customers placed more than 20 orders?
FIND customers c, c orders o
FILTER count(o) > 20
FETCH c.company_name customer, count(o) orders DESC

Question: Which customers have never ordered anything?
FIND customers c
FILTER NOT EXISTS (c orders o)
FETCH c.company_name customer

Question: Who is the manager of each employee?
FIND employees e, e VIA reports_to + employees m
FETCH e.last_name employee ASC, m.last_name manager

Question: Which products cost more than the average of their category?
WITH average AS (
    FIND products p2, p2 categories c2
    FETCH c2.category_id category_id, avg(p2.unit_price) price
)
FIND products p, p categories c, c average a
FILTER p.unit_price > a.price
FETCH c.category_name category, p.product_name product, p.unit_price price, a.price average_price
