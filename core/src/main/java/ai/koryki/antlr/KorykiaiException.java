/*
 * Copyright 2025-2026 Johannes Zemlin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package ai.koryki.antlr;

public class KorykiaiException extends RuntimeException {

    private static final long serialVersionUID = 7209328349741153513L;

    private Message text;

    public KorykiaiException() {
        super();
    }

    /**
     * With a text that can be read in several languages; {@link #getMessage()} is the English one.
     */
    public KorykiaiException(Message text) {
        this(text, null);
    }

    public KorykiaiException(Message text, Throwable cause) {
        super(text.toString(), cause);
        this.text = text;
    }

    /** What went wrong, to be read in a language. */
    public Message getText() {
        return text != null ? text : Message.plain(getMessage());
    }

    public KorykiaiException(String msg) {

        super(msg);
    }

    public KorykiaiException(Throwable cause) {

        super(cause);
    }

    public KorykiaiException(String msg, Throwable cause) {

        super(msg, cause);
    }
}
