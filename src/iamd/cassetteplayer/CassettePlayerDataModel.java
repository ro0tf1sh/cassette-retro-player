package iamd.cassetteplayer;

public class CassettePlayerDataModel
{
    enum Status
    { 
        RWND, 
        PLAY, 
        FFWD,
        STOP;
    }
    
    private Status status;

    public Status getStatus()
    {
        return this.status;
    }

    public void setStatus(Status status)
    {
        this.status = status;
    }
}
