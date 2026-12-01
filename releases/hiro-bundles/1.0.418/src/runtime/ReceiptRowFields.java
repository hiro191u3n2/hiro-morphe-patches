package app.zipper.knot;
final class ReceiptRowFields {
    static String[] fields(String model) {
        switch (model) {
            case "bg1.c": return new String[] {"a", "m"};
            case "qf1.c": return new String[] {"a", "m"};
            case "ve1.c": return new String[] {"a", "m"};
            case "he1.c": return new String[] {"a", "m"};
            case "te1.c": return new String[] {"a", "m"};
            case "m91.c": return new String[] {"a", "m"};
            case "r81.c": return new String[] {"a", "m"};
            case "s81.c": return new String[] {"a", "m"};
            default: return null;
        }
    }
}
