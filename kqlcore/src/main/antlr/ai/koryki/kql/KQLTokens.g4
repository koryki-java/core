/*
 * Copyright 2025-2026 Johannes Zemlin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

lexer grammar KQLTokens;

// Only the tokens core actually needs.
//
// Not here: the 22 VISUALIZE keywords. They live in KQLVizLexer.g4 of the standalone project
// kqlvisualize (repository ai.koryki.visualize). So the core lexer does not know the word
// VISUALIZE -- such a query already fails at lexing. That is the price of the clean separation:
// the message does not name 'VISUALIZE' but breaks the word up into unknown character sequences.
//
// Also removed, because no rule on either side references them:
//   RANGE SEMICOLON COLON LEFT_CURLY RIGHT_CURLY
// Kept despite having no parser reference: SINGLE_QUOTE and HASHMARK (used by SQ_STRING and
// PLACEHOLDER respectively in the lexer itself) as well as COMMENT/LINE_COMMENT/WS (channel
// HIDDEN).

// Every token lives here, and the ORDER IS SIGNIFICANT: the first rule that matches wins, so
// the keywords must stay ahead of ID. (In this grammar ID is lowercase-only, so the keywords
// could not collide anyway — but the ordering is preserved verbatim rather than relied upon.)

OVER : 'OVER';
ORDER : 'ORDER';
PARTITION : 'PARTITION';
ROWS : 'ROWS';
UNBOUNDED : 'UNBOUNDED';
PRECEDING : 'PRECEDING';
FOLLOWING : 'FOLLOWING';
CURRENT : 'CURRENT';
ROW : 'ROW';

WITH : 'WITH';
AS : 'AS';
LIMIT : 'LIMIT';
DESC : 'DESC';
ASC : 'ASC';
// NULL sorts last in either direction; these two put it first.
DESC_NULLS_FIRST : 'DESC_NULLS_FIRST';
ASC_NULLS_FIRST : 'ASC_NULLS_FIRST';
FIND : 'FIND';
FILTER : 'FILTER';
FETCH : 'FETCH';
AND : 'AND';
OR : 'OR';
NOT : 'NOT';
SET_UNION : 'UNION';
SET_UNIONALL : 'UNIONALL';
SET_MINUS : 'MINUS';
SET_INTERSECT : 'INTERSECT';
EXISTS : 'EXISTS';

DISTINCT : 'DISTINCT';
ROLLUP : 'ROLLUP';

TIMESTAMP_STRING
 : '"' YYYY '-' MM '-' DD ' ' HH ':' MI ':' SS ('.' DIGIT DIGIT DIGIT)? (('+'|'-') HH ':' MI | 'Z')? '"'
;

DATE_STRING
 : '"' YYYY '-' MM '-' DD '"'
;

TIME_STRING
 : '"' HH ':' MI ':' SS ('.' DIGIT DIGIT DIGIT)? (('+'|'-') HH ':' MI | 'Z')? '"'
;

fragment DIGIT
 : [0-9]
;

fragment YYYY
 : DIGIT DIGIT DIGIT DIGIT
;

fragment MM
 : '0' [1-9]
| '1' [0-2]
;

fragment DD
 : '0' [1-9]
| [12] DIGIT
| '3' [01]
;

fragment HH
 : [01] DIGIT
| '2' [0-3]
;

fragment MI
: [0-5] DIGIT
;

fragment SS
: [0-5] DIGIT
;

INT
:DIGIT+
;

NUMBER
: ('.' DIGIT+ | DIGIT+ '.' DIGIT*)
;

STRING
: '"' ('\\"' | .)*? '"'
;

SQ_STRING
: SINGLE_QUOTE ('\\\'' | .)*? SINGLE_QUOTE
;

// Postfix selectors on ARRAY/LIST, MAP and STRUCT values. One token each, so no whitespace inside:
//   @1  @-1  @1:3  @2:  @:3   1-based position or slice, negative counts from the end
//   @name                     struct field, map key; as a primary expression a lambda parameter
//   @'Order Id'               field or key that is not a lowercase ID
SELECTOR_INT: AT ( SEL_IDX (':' SEL_IDX?)? | ':' SEL_IDX );
SELECTOR_ID: AT ID;
SELECTOR_NAME: AT SQ_STRING;

fragment SEL_IDX
: '-'? INT
;


fragment LOWER
: [a-z_]
;

SINGLE_QUOTE: '\'';
DOT: '.';
BAR: '-';
VIA: 'VIA';
FULL: 'FULL';
CROSS: 'CROSS';

// Lambda arrow. Only ever inside a function argument; the 11 `->` in the fixture corpus are comments.
ARROW: '->';
EQUALS: '=';
HASHMARK: '#';
AT: '@';
COMMA: ',';
PLUS: '+';
MULT: '*';
DIV: '/';
LEFT_PAREN: '(';
RIGHT_PAREN: ')';
LEFT_BRACKET:              '[';
RIGHT_BRACKET:             ']';

LESS: '<';
GREATER: '>';
LESSEQ: '<=';
GREATEREQ: '>=';
// '<>' is the canonical spelling (SQL standard); '!=' is accepted and normalized to it
// by the query mapper, so the catalog and the model carry one surface text.
NOTEQ: '<>' | '!=';
LIKE: 'LIKE';
BETWEEN: 'BETWEEN';
ISNULL: 'ISNULL';
IN: 'IN';
NULL: 'NULL';
// Boolean literals. Upper case like NULL, so they can never collide with ID (lower case only).
TRUE: 'TRUE';
FALSE: 'FALSE';

PLACEHOLDER :
HASHMARK (LOWER | DIGIT)+
;

ID
: LOWER (LOWER | DIGIT)*
;

DURATION : (DIGIT+ ('ms'|'s'|'min'|'h'|'d'|'w'|'mo'|'q'|'y'))+;

COMMENT
: '/*' .*? '*/' -> channel(HIDDEN)
;

LINE_COMMENT
: '//' .*? '\r'? '\n' -> channel(HIDDEN)
;

WS
: [ \t\n\r]+ -> channel(HIDDEN)
;
