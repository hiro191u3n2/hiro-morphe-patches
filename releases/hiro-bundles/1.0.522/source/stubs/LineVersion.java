package app.zipper.knot;
public class LineVersion {
    public static class Config {
        public Unsend unsend = new Unsend();
        public static class Unsend {
            public String operationTypeField="c",operationParam3Field="i",incomingMessageTypeField="d";
        }
    }
}
